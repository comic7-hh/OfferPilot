package com.offerpilot.server;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.offerpilot.pojo.entity.SysUser;
import com.offerpilot.server.mapper.SysUserMapper;
import org.mindrot.jbcrypt.BCrypt;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

import java.util.List;

@SpringBootApplication(scanBasePackages = {"com.offerpilot"})
@MapperScan("com.offerpilot.server.mapper")
public class OfferPilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(OfferPilotApplication.class, args);
    }

    @Bean
    public CommandLineRunner initAdmin(
            SysUserMapper userMapper,
            @Value("${ADMIN_INIT_PASSWORD:}") String adminInitPassword
    ) {
        return args -> {
            List<SysUser> admins = userMapper.selectList(
                    new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "admin")
            );
            // 已有管理员账号时保留原 BCrypt 加密密码，绝不覆盖重置
            if (admins != null && !admins.isEmpty()) {
                return;
            }
            if (StrUtil.isBlank(adminInitPassword)) {
                return;
            }
            SysUser admin = new SysUser();
            admin.setUsername("admin");
            admin.setEmail("admin@offerpilot.com");
            admin.setPasswordHash(BCrypt.hashpw(adminInitPassword.trim(), BCrypt.gensalt()));
            admin.setRole("ADMIN");
            userMapper.insert(admin);
        };
    }
}
