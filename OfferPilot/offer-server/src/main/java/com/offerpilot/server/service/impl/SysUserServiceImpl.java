package com.offerpilot.server.service.impl;

import cn.hutool.captcha.CaptchaUtil;
import cn.hutool.captcha.LineCaptcha;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.common.utils.JwtUtils;
import com.offerpilot.pojo.dto.LoginDTO;
import com.offerpilot.pojo.dto.RegisterDTO;
import com.offerpilot.pojo.entity.SysUser;
import com.offerpilot.pojo.vo.CaptchaVO;
import com.offerpilot.pojo.vo.LoginVO;
import com.offerpilot.server.mapper.SysUserMapper;
import com.offerpilot.server.service.SysUserService;
import org.mindrot.jbcrypt.BCrypt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Value("${jwt.secret}")
    private String jwtSecret;
    @Value("${jwt.access-expiration}")
    private long accessExpiration;
    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    private static final String CAPTCHA_KEY_PREFIX = "captcha:";

    @Override
    public CaptchaVO generateCaptcha() {
        LineCaptcha lineCaptcha = CaptchaUtil.createLineCaptcha(120, 48, 4, 20);
        String code = lineCaptcha.getCode();
        String uuid = UUID.fastUUID().toString();
        redisTemplate.opsForValue().set(CAPTCHA_KEY_PREFIX + uuid, code, 5, TimeUnit.MINUTES);
        return new CaptchaVO(uuid, lineCaptcha.getImageBase64Data());
    }

    @Override
    public void register(RegisterDTO dto) {
        String redisCode = redisTemplate.opsForValue().get(CAPTCHA_KEY_PREFIX + dto.getUuid());
        if (redisCode == null || !redisCode.equalsIgnoreCase(dto.getCaptchaCode())) {
            throw new BaseException("验证码错误或已失效");
        }
        redisTemplate.delete(CAPTCHA_KEY_PREFIX + dto.getUuid());

        boolean isEmail = dto.getAccount().contains("@");
        String email = isEmail ? dto.getAccount() : null;
        String phone = !isEmail ? dto.getAccount() : null;

        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, dto.getUsername());
        if (email != null) wrapper.or().eq(SysUser::getEmail, email);
        if (phone != null) wrapper.or().eq(SysUser::getPhone, phone);
        
        if (this.baseMapper.selectCount(wrapper) > 0) {
            throw new BaseException("用户名或账号(邮箱/手机号)已被注册");
        }

        SysUser user = new SysUser();
        user.setUsername(dto.getUsername());
        user.setEmail(email);
        user.setPhone(phone);
        user.setPasswordHash(BCrypt.hashpw(dto.getPassword(), BCrypt.gensalt()));
        user.setRole("USER");
        this.baseMapper.insert(user);
    }

    @Override
    public LoginVO login(LoginDTO dto) {
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<>();
        query.eq(SysUser::getUsername, dto.getAccount())
             .or().eq(StrUtil.isNotBlank(dto.getAccount()), SysUser::getEmail, dto.getAccount())
             .or().eq(StrUtil.isNotBlank(dto.getAccount()), SysUser::getPhone, dto.getAccount());
             
        List<SysUser> users = this.baseMapper.selectList(query);
        if (users == null || users.isEmpty()) {
            throw new BaseException("账号或密码错误");
        }
        
        SysUser user = users.get(users.size() - 1);
        if ("BANNED".equalsIgnoreCase(user.getStatus()) || isUserBanned(user.getId())) {
            throw new BaseException("该账号已被系统管理员封禁，无法登录系统。如有疑问请联系管理员");
        }

        if (!BCrypt.checkpw(dto.getPassword(), user.getPasswordHash())) {
            throw new BaseException("账号或密码错误");
        }

        String identity = user.getUsername() != null ? user.getUsername() : user.getEmail();
        String accessToken = JwtUtils.createToken(identity, user.getId(), user.getRole(), "ACCESS", jwtSecret, accessExpiration);
        String refreshToken = JwtUtils.createToken(identity, user.getId(), user.getRole(), "REFRESH", jwtSecret, refreshExpiration);

        LoginVO vo = new LoginVO();
        vo.setAccessToken(accessToken);
        vo.setRefreshToken(refreshToken);
        vo.setEmail(user.getEmail());
        vo.setRole(user.getRole());
        return vo;
    }

    @Override
    public LoginVO refresh(String refreshToken) {
        if (StrUtil.isBlank(refreshToken)) {
            throw new BaseException("刷新凭证为空，请重新登录");
        }
        java.util.Map<String, Object> payloads = JwtUtils.parseToken(refreshToken, jwtSecret);
        if (payloads == null) {
            throw new BaseException("刷新凭证已过期，请重新登录");
        }
        Object typeObj = payloads.get("tokenType");
        if (typeObj != null && !"REFRESH".equalsIgnoreCase(String.valueOf(typeObj))) {
            throw new BaseException("非法的刷新凭证，请重新登录");
        }
        Object uidObj = payloads.get("userId");
        if (uidObj == null) {
            throw new BaseException("刷新凭证缺少用户信息，请重新登录");
        }
        Long userId = (uidObj instanceof Number) ? ((Number) uidObj).longValue() : Long.parseLong(String.valueOf(uidObj));
        if (isUserBanned(userId)) {
            throw new BaseException("该账号已被系统管理员封禁");
        }
        Object iatObj = payloads.get("iat");
        Long iat = (iatObj instanceof Number) ? ((Number) iatObj).longValue() : null;
        if (isTokenKickedOut(userId, iat)) {
            throw new BaseException("登录凭证已失效（已被管理员强制下线），请重新登录");
        }
        SysUser user = this.baseMapper.selectById(userId);
        if (user == null || "BANNED".equalsIgnoreCase(user.getStatus())) {
            throw new BaseException("账号状态异常，请重新登录");
        }
        String identity = user.getUsername() != null ? user.getUsername() : user.getEmail();
        LoginVO vo = new LoginVO();
        vo.setAccessToken(JwtUtils.createToken(identity, user.getId(), user.getRole(), "ACCESS", jwtSecret, accessExpiration));
        vo.setRefreshToken(JwtUtils.createToken(identity, user.getId(), user.getRole(), "REFRESH", jwtSecret, refreshExpiration));
        vo.setEmail(user.getEmail());
        vo.setRole(user.getRole());
        return vo;
    }

    public static final String KEY_USER_BAN_PREFIX = "sys:user:ban:";
    public static final String KEY_USER_KICKOUT_PREFIX = "sys:user:kickout:";

    @Override
    public void updateUserStatus(Long userId, String status) {
        if (userId == null) {
            throw new BaseException("用户ID不能为空");
        }
        if (userId == 1L) {
            throw new BaseException("系统初始超级管理员受保护，不可更改状态");
        }
        if (!"ACTIVE".equalsIgnoreCase(status) && !"BANNED".equalsIgnoreCase(status)) {
            throw new BaseException("非法的状态值，仅支持 ACTIVE 或 BANNED");
        }

        SysUser user = this.baseMapper.selectById(userId);
        if (user == null) {
            throw new BaseException("用户不存在");
        }

        String upperStatus = status.toUpperCase();
        user.setStatus(upperStatus);
        user.setUpdatedAt(java.time.LocalDateTime.now());
        this.baseMapper.updateById(user);

        if ("BANNED".equals(upperStatus)) {
            // 写入 Redis 封禁标识并同时强制下线
            redisTemplate.opsForValue().set(KEY_USER_BAN_PREFIX + userId, "1", 7, TimeUnit.DAYS);
            kickoutUser(userId);
        } else {
            redisTemplate.delete(KEY_USER_BAN_PREFIX + userId);
        }
    }

    @Override
    public void kickoutUser(Long userId) {
        if (userId == null) {
            throw new BaseException("用户ID不能为空");
        }
        if (userId == 1L) {
            throw new BaseException("系统初始超级管理员不可被强制下线");
        }
        long nowSeconds = System.currentTimeMillis() / 1000;
        redisTemplate.opsForValue().set(KEY_USER_KICKOUT_PREFIX + userId, String.valueOf(nowSeconds), 7, TimeUnit.DAYS);
    }

    @Override
    public void resetUserPassword(Long userId, String newPassword) {
        if (userId == null) {
            throw new BaseException("用户ID不能为空");
        }
        if (userId == 1L) {
            throw new BaseException("系统初始超级管理员密码受到系统保护，不可重置");
        }

        SysUser user = this.baseMapper.selectById(userId);
        if (user == null) {
            throw new BaseException("未找到该用户");
        }

        String pwd = StrUtil.isNotBlank(newPassword) ? newPassword.trim() : "123456";
        user.setPasswordHash(BCrypt.hashpw(pwd, BCrypt.gensalt()));
        user.setUpdatedAt(java.time.LocalDateTime.now());
        this.baseMapper.updateById(user);

        // 联动强制下线，迫使其使用新密码重新登录
        kickoutUser(userId);
    }

    @Override
    public boolean isUserBanned(Long userId) {
        if (userId == null) return false;
        String val = redisTemplate.opsForValue().get(KEY_USER_BAN_PREFIX + userId);
        if ("1".equals(val)) return true;
        SysUser user = this.baseMapper.selectById(userId);
        return user != null && "BANNED".equalsIgnoreCase(user.getStatus());
    }

    @Override
    public boolean isTokenKickedOut(Long userId, Long iatSeconds) {
        if (userId == null || iatSeconds == null) return false;
        String kickStr = redisTemplate.opsForValue().get(KEY_USER_KICKOUT_PREFIX + userId);
        if (StrUtil.isNotBlank(kickStr)) {
            try {
                long kickTimestamp = Long.parseLong(kickStr);
                return iatSeconds <= kickTimestamp;
            } catch (Exception ignored) {}
        }
        return false;
    }
}
