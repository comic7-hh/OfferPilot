package com.offerpilot.pojo.vo;

import lombok.Data;

@Data
public class LoginVO {
    private String accessToken;
    private String refreshToken;
    private String email;
    private String role;
}
