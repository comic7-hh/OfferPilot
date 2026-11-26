package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.pojo.dto.LoginDTO;
import com.offerpilot.pojo.dto.RegisterDTO;
import com.offerpilot.pojo.vo.CaptchaVO;
import com.offerpilot.pojo.vo.LoginVO;
import com.offerpilot.server.service.SysUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private SysUserService sysUserService;

    @GetMapping("/captcha")
    public Result<CaptchaVO> getCaptcha() {
        return Result.success(sysUserService.generateCaptcha());
    }

    @PostMapping("/register")
    public Result<String> register(@RequestBody RegisterDTO dto) {
        sysUserService.register(dto);
        return Result.success("注册成功");
    }

    @PostMapping("/login")
    public Result<LoginVO> login(@RequestBody LoginDTO dto) {
        return Result.success(sysUserService.login(dto));
    }

    @PostMapping("/refresh")
    public Result<LoginVO> refresh(@RequestBody java.util.Map<String, String> body) {
        String refreshToken = body != null ? body.get("refreshToken") : null;
        return Result.success(sysUserService.refresh(refreshToken));
    }
}
