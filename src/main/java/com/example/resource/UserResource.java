package com.example.resource;

import com.example.model.User;
import com.example.service.UserService;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Path("/api/users")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class UserResource {
    
    @Inject
    UserService userService;
    
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    );
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 128;
    private static final int MIN_USERNAME_LENGTH = 3;
    private static final int MAX_USERNAME_LENGTH = 50;
    private static final int MAX_PAGE_SIZE = 100;
    
    private Map<String, Object> sanitizeUser(User user) {
        Map<String, Object> sanitized = new HashMap<>();
        sanitized.put("id", user.getId());
        sanitized.put("username", user.getUsername());
        sanitized.put("email", user.getEmail());
        sanitized.put("role", user.getRole());
        sanitized.put("createdAt", user.getCreatedAt());
        sanitized.put("active", user.isActive());
        return sanitized;
    }
    
    private Map<String, Object> createErrorResponse(String message) {
        Map<String, Object> error = new HashMap<>();
        error.put("error", message);
        return error;
    }
    
    private Map<String, Object> createSuccessResponse(String message) {
        Map<String, Object> success = new HashMap<>();
        success.put("message", message);
        return success;
    }
    
    @GET
    public Response getAllUsers(@QueryParam("page") @DefaultValue("0") int page,
                                @QueryParam("size") @DefaultValue("20") int size) {
        if (page < 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Invalid page number"))
                    .build();
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Invalid page size. Must be between 1 and " + MAX_PAGE_SIZE))
                    .build();
        }
        
        List<User> allUsers = userService.getAllUsers();
        int start = page * size;
        int end = Math.min(start + size, allUsers.size());
        
        if (start >= allUsers.size()) {
            return Response.ok(List.of()).build();
        }
        
        List<Map<String, Object>> sanitizedUsers = allUsers.subList(start, end).stream()
                .map(this::sanitizeUser)
                .collect(Collectors.toList());
        
        Map<String, Object> response = new HashMap<>();
        response.put("users", sanitizedUsers);
        response.put("total", allUsers.size());
        response.put("page", page);
        response.put("size", size);
        
        return Response.ok(response).build();
    }
    
    @GET
    @Path("/{id}")
    public Response getUserById(@PathParam("id") Long id) {
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Invalid user ID"))
                    .build();
        }
        
        Optional<User> user = userService.findUserById(id);
        
        if (user.isPresent()) {
            return Response.ok(sanitizeUser(user.get())).build();
        } else {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(createErrorResponse("Resource not found"))
                    .build();
        }
    }
    
    @POST
    public Response createUser(UserCreationRequest request) {
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Request body is required"))
                    .build();
        }
        
        if (request.username == null || request.username.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Username is required"))
                    .build();
        }
        
        String trimmedUsername = request.username.trim();
        if (trimmedUsername.length() < MIN_USERNAME_LENGTH || trimmedUsername.length() > MAX_USERNAME_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Username must be between " + MIN_USERNAME_LENGTH + " and " + MAX_USERNAME_LENGTH + " characters"))
                    .build();
        }
        
        if (request.email == null || request.email.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Email is required"))
                    .build();
        }
        
        String trimmedEmail = request.email.trim();
        if (!EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Invalid email format"))
                    .build();
        }
        
        if (request.password == null || request.password.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Password is required"))
                    .build();
        }
        
        if (request.password.length() < MIN_PASSWORD_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Password must be at least " + MIN_PASSWORD_LENGTH + " characters"))
                    .build();
        }
        
        if (request.password.length() > MAX_PASSWORD_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Password must not exceed " + MAX_PASSWORD_LENGTH + " characters"))
                    .build();
        }
        
        try {
            User user = userService.createUser(trimmedUsername, trimmedEmail, request.password);
            return Response.status(Response.Status.CREATED)
                    .entity(sanitizeUser(user))
                    .build();
        } catch (IllegalArgumentException e) {
            return Response.status(Response.Status.CONFLICT)
                    .entity(createErrorResponse("Username or email already exists"))
                    .build();
        }
    }
    
    @PUT
    @Path("/{id}/password")
    public Response updatePassword(@PathParam("id") Long id, PasswordUpdateRequest request) {
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Invalid user ID"))
                    .build();
        }
        
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Request body is required"))
                    .build();
        }
        
        if (request.oldPassword == null || request.oldPassword.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Old password is required"))
                    .build();
        }
        
        if (request.newPassword == null || request.newPassword.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("New password is required"))
                    .build();
        }
        
        if (request.newPassword.length() < MIN_PASSWORD_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("New password must be at least " + MIN_PASSWORD_LENGTH + " characters"))
                    .build();
        }
        
        if (request.newPassword.length() > MAX_PASSWORD_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("New password must not exceed " + MAX_PASSWORD_LENGTH + " characters"))
                    .build();
        }
        
        boolean success = userService.updateUserPassword(id, request.oldPassword, request.newPassword);
        
        if (success) {
            return Response.ok(createSuccessResponse("Password updated successfully")).build();
        } else {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Operation failed"))
                    .build();
        }
    }
    
    @POST
    @Path("/authenticate")
    public Response authenticate(AuthenticationRequest request) {
        if (request == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Request body is required"))
                    .build();
        }
        
        if (request.username == null || request.username.trim().isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Username is required"))
                    .build();
        }
        
        if (request.password == null || request.password.isEmpty()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Password is required"))
                    .build();
        }
        
        boolean authenticated = userService.authenticateUser(request.username.trim(), request.password);
        
        if (authenticated) {
            return Response.ok(createSuccessResponse("Authentication successful")).build();
        } else {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity(createErrorResponse("Authentication failed"))
                    .build();
        }
    }
    
    @DELETE
    @Path("/{id}")
    public Response deleteUser(@PathParam("id") Long id) {
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity(createErrorResponse("Invalid user ID"))
                    .build();
        }
        
        boolean deleted = userService.deleteUser(id);
        
        if (deleted) {
            return Response.ok(createSuccessResponse("Operation completed")).build();
        } else {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(createErrorResponse("Resource not found"))
                    .build();
        }
    }
    
    @GET
    @Path("/count")
    public Response getUserCount() {
        int count = userService.getUserCount();
        Map<String, Object> response = new HashMap<>();
        response.put("count", count);
        return Response.ok(response).build();
    }
    
    public static class UserCreationRequest {
        public String username;
        public String email;
        public String password;
    }
    
    public static class PasswordUpdateRequest {
        public String oldPassword;
        public String newPassword;
    }
    
    public static class AuthenticationRequest {
        public String username;
        public String password;
    }
}
