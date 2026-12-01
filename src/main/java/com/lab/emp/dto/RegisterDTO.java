package com.lab.emp.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;
import java.io.Serializable;

/**
 * 注册请求参数。
 *
 * <p>与 {@link UserCreateDTO} 的区别在于**权限边界**：管理员建号可以指定状态，
 * 自助注册只能得到一个默认 VIEWER 角色、状态固定启用。两者共用同一个 DTO 的话，
 * 迟早有人把「状态」字段接到注册接口上，于是新注册的账号可以自己填「启用/停用」。
 *
 * <p>口令强度只做长度与字符集约束（6-32 位，字母数字下划线），不引入复杂度校验：
 * 课程环境里这套规则足够拦住空口令与明显的弱口令，真正的强度策略是另一个话题。
 */
@Data
public class RegisterDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_]{3,20}$", message = "用户名只能是 3-20 位的字母、数字或下划线")
    private String username;

    @NotBlank(message = "口令不能为空")
    @Size(min = 6, max = 32, message = "口令长度需在 6-32 位之间")
    @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "口令只能包含字母、数字或下划线")
    private String password;

    @Size(max = 50, message = "显示名长度不能超过 50")
    private String displayName;
}
