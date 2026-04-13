package com.example.resource;

import com.example.model.User;
import com.example.service.UserService;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Path("/api/users")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class UserResource {

    @Inject
    UserService userService;

    // 邮箱格式验证正则
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    @GET
    public Response getAllUsers(
            @QueryParam("page") @DefaultValue("0") int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        // FIX 7: 添加分页支持，防止返回过大的列表
        if (page < 0) {
            page = 0;
        }
        if (size < 1 || size > 100) {
            size = 20;
        }

        List<User> allUsers = userService.getAllUsers();
        int total = allUsers.size();
        int fromIndex = page * size;
        int toIndex = Math.min(fromIndex + size, total);

        List<User> paginatedUsers = fromIndex < total ? allUsers.subList(fromIndex, toIndex) : List.of();

        return Response.ok(paginatedUsers)
                .header("X-Total-Count", total)
                .header("X-Page", page)
                .header("X-Page-Size", size)
                .build();
    }

    @GET
    @Path("/{id}")
    public Response getUserById(@PathParam("id") Long id) {
        // FIX 8: 添加输入参数验证
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Invalid user ID\"}")
                    .build();
        }

        Optional<User> user = userService.findUserById(id);

        if (user.isPresent()) {
            // FIX 7: 不返回密码字段
            User userWithoutPassword = maskPassword(user.get());
            return Response.ok(userWithoutPassword).build();
        } else {
            // FIX 7: 统一错误响应，不泄露系统内部信息
            return Response.status(Response.Status.NOT_FOUND)
                    .entity("{\"error\": \"Resource not found\"}")
                    .build();
        }
    }

    @POST
    public Response createUser(@Valid UserCreationRequest request) {
        // FIX 8: 增强请求体验证
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Request body is required\"}")
                    .build();
        }

        // 验证用户名格式
        if (request.username == null || request.username.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Username is required\"}")
                    .build();
        }
        if (request.username.length() < 3 || request.username.length() > 50) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Username must be between 3 and 50 characters\"}")
                    .build();
        }

        // FIX 8: 验证邮箱格式
        if (request.email == null || request.email.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Email is required\"}")
                    .build();
        }
        if (!EMAIL_PATTERN.matcher(request.email).matches()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Invalid email format\"}")
                    .build();
        }

        // FIX 8: 验证密码强度
        if (request.password == null || request.password.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Password is required\"}")
                    .build();
        }
        if (request.password.length() < 8) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Password must be at least 8 characters long\"}")
                    .build();
        }

        try {
            User user = userService.createUser(request.username.trim(), request.email.trim(), request.password);
            // FIX 7: 不返回密码
            User userWithoutPassword = maskPassword(user);
            return Response.status(Response.Status.CREATED).entity(userWithoutPassword).build();
        } catch (IllegalArgumentException e) {
            // FIX 7: 统一错误响应
            return Response.status(Response.Status.CONFLICT)
                    .entity("{\"error\": \"Resource already exists\"}")
                    .build();
        }
    }

    @PUT
    @Path("/{id}/password")
    public Response updatePassword(@PathParam("id") Long id, PasswordUpdateRequest request) {
        // FIX 8: 验证ID
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Invalid user ID\"}")
                    .build();
        }

        // FIX 8: 验证请求体
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Request body is required\"}")
                    .build();
        }
        if (request.oldPassword == null || request.oldPassword.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Old password is required\"}")
                    .build();
        }
        if (request.newPassword == null || request.newPassword.length() < 8) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"New password must be at least 8 characters long\"}")
                    .build();
        }

        boolean success = userService.updateUserPassword(id, request.oldPassword, request.newPassword);

        if (success) {
            return Response.ok("{\"message\": \"Password updated successfully\"}").build();
        } else {
            // FIX 7: 统一错误响应，不泄露具体失败原因
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Failed to update password\"}")
                    .build();
        }
    }

    @POST
    @Path("/authenticate")
    public Response authenticate(AuthenticationRequest request) {
        // FIX 8: 验证请求体
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Request body is required\"}")
                    .build();
        }
        if (request.username == null || request.username.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Username is required\"}")
                    .build();
        }
        if (request.password == null || request.password.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Password is required\"}")
                    .build();
        }

        boolean authenticated = userService.authenticateUser(request.username, request.password);

        if (authenticated) {
            return Response.ok("{\"message\": \"Authentication successful\"}").build();
        } else {
            // FIX 7: 统一错误响应
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("{\"error\": \"Authentication failed\"}")
                    .build();
        }
    }

    @DELETE
    @Path("/{id}")
    public Response deleteUser(@PathParam("id") Long id) {
        // FIX 8: 验证ID
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Invalid user ID\"}")
                    .build();
        }

        boolean deleted = userService.deleteUser(id);

        if (deleted) {
            return Response.ok("{\"message\": \"User deleted successfully\"}").build();
        } else {
            // FIX 7: 统一错误响应
            return Response.status(Response.Status.NOT_FOUND)
                    .entity("{\"error\": \"Resource not found\"}")
                    .build();
        }
    }

    @GET
    @Path("/count")
    public Response getUserCount() {
        int count = userService.getUserCount();
        return Response.ok("{\"count\": " + count + "}").build();
    }

    /**
     * FIX 7: 隐藏用户密码字段
     */
    private User maskPassword(User user) {
        User masked = new User();
        masked.setId(user.getId());
        masked.setUsername(user.getUsername());
        masked.setEmail(user.getEmail());
        masked.setPassword("***HIDDEN***");
        masked.setRole(user.getRole());
        masked.setCreatedAt(user.getCreatedAt());
        masked.setActive(user.isActive());
        masked.setLoginAttempts(user.getLoginAttempts());
        return masked;
    }

    // Request DTOs with validation annotations
    public static class UserCreationRequest {
        @NotBlank(message = "Username is required")
        @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
        public String username;

        @NotBlank(message = "Email is required")
        @Email(message = "Invalid email format")
        public String email;

        @NotBlank(message = "Password is required")
        @Size(min = 8, message = "Password must be at least 8 characters long")
        public String password;
    }

    public static class PasswordUpdateRequest {
        @NotBlank(message = "Old password is required")
        public String oldPassword;

        @NotBlank(message = "New password is required")
        @Size(min = 8, message = "New password must be at least 8 characters long")
        public String newPassword;
    }

    public static class AuthenticationRequest {
        @NotBlank(message = "Username is required")
        public String username;

        @NotBlank(message = "Password is required")
        public String password;
    }
}
