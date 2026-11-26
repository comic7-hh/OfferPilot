package com.offerpilot.server.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.offerpilot.pojo.dto.LoginDTO;
import com.offerpilot.pojo.dto.RegisterDTO;
import com.offerpilot.pojo.entity.SysUser;
import com.offerpilot.pojo.vo.CaptchaVO;
import com.offerpilot.pojo.vo.LoginVO;

public interface SysUserService extends IService<SysUser> {
    CaptchaVO generateCaptcha();
    void register(RegisterDTO registerDTO);
    LoginVO login(LoginDTO loginDTO);
    LoginVO refresh(String refreshToken);

    void updateUserStatus(Long userId, String status);
    void kickoutUser(Long userId);
    void resetUserPassword(Long userId, String newPassword);
    boolean isUserBanned(Long userId);
    boolean isTokenKickedOut(Long userId, Long iatSeconds);
}
