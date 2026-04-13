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

@Path("/api/users")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class UserResource {
    
    @Inject
    UserService userService;
    
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$");
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PAGE_SIZE = 50;
    
    @GET
    public Response getAllUsers(@QueryParam("page") @DefaultValue("0") int page,
                                @QueryParam("size") @DefaultValue("20") int size) {
        if (page < 0) page = 0;
        if (size < 1 || size > MAX_PAGE_SIZE) size = 20;
        
        List<User> allUsers = userService.getAllUsers();
        int start = page * size;
        int end = Math.min(start + size, allUsers.size());
        
        Map<String, Object> response = new HashMap<>();
        response.put("users", start < allUsers.size() ? allUsers.subList(start, end) : List.of());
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
                    .entity("{\"error\": \"Invalid request\"}")
                    .build();
        }
        
        Optional<User> user = userService.findUserById(id);
        
        if (user.isPresent()) {
            Map<String, Object> userResponse = new HashMap<>();
            userResponse.put("id", user.get().getId());
            userResponse.put("username", user.get().getUsername());
            userResponse.put("email", user.get().getEmail());
            userResponse.put("createdAt", user.get().getCreatedAt());
            userResponse.put("active", user.get().isActive());
            return Response.ok(userResponse).build();
        } else {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("{\"error\": \"Unauthorized\"}")
                    .build();
        }
    }
    
    @POST
    public Response createUser(UserCreationRequest request) {
        if (request.username == null || request.username.trim().isEmpty() || request.username.length() < 3) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Username must be at least 3 characters\"}")
                    .build();
        }
        
        if (request.email == null || request.email.trim().isEmpty() || 
            !EMAIL_PATTERN.matcher(request.email).matches()) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Valid email is required\"}")
                    .build();
        }
        
        if (request.password == null || request.password.length() < MIN_PASSWORD_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Password must be at least 8 characters\"}")
                    .build();
        }
        
        try {
            User user = userService.createUser(request.username, request.email, request.password);
            
            Map<String, Object> userResponse = new HashMap<>();
            userResponse.put("id", user.getId());
            userResponse.put("username", user.getUsername());
            userResponse.put("email", user.getEmail());
            userResponse.put("createdAt", user.getCreatedAt());
            
            return Response.status(Response.Status.CREATED).entity(userResponse).build();
        } catch (IllegalArgumentException e) {
            return Response.status(Response.Status.CONFLICT)
                    .entity("{\"error\": \"Username or email already exists\"}")
                    .build();
        }
    }
    
    @PUT
    @Path("/{id}/password")
    public Response updatePassword(@PathParam("id") Long id, PasswordUpdateRequest request) {
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Invalid request\"}")
                    .build();
        }
        
        if (request.newPassword == null || request.newPassword.length() < MIN_PASSWORD_LENGTH) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"New password must be at least 8 characters\"}")
                    .build();
        }
        
        boolean success = userService.updateUserPassword(id, request.oldPassword, request.newPassword);
        
        if (success) {
            return Response.ok("{\"message\": \"Success\"}").build();
        } else {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("{\"error\": \"Unauthorized\"}")
                    .build();
        }
    }
    
    @POST
    @Path("/authenticate")
    public Response authenticate(AuthenticationRequest request) {
        if (request.username == null || request.password == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Username and password required\"}")
                    .build();
        }
        
        boolean authenticated = userService.authenticateUser(request.username, request.password);
        
        if (authenticated) {
            return Response.ok("{\"message\": \"Success\"}").build();
        } else {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("{\"error\": \"Unauthorized\"}")
                    .build();
        }
    }
    
    @DELETE
    @Path("/{id}")
    public Response deleteUser(@PathParam("id") Long id) {
        if (id == null || id <= 0) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("{\"error\": \"Invalid request\"}")
                    .build();
        }
        
        boolean deleted = userService.deleteUser(id);
        
        if (deleted) {
            return Response.ok("{\"message\": \"Success\"}").build();
        } else {
            return Response.status(Response.Status.UNAUTHORIZED)
                    .entity("{\"error\": \"Unauthorized\"}")
                    .build();
        }
    }
    
    @GET
    @Path("/count")
    public Response getUserCount() {
        int count = userService.getUserCount();
        return Response.ok("{\"count\": " + count + "}").build();
    }
    
    // Request DTOs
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