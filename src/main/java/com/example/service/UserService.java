package com.example.service;

import com.example.model.User;
import com.example.model.UserRole;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@ApplicationScoped
public class UserService {
    
    private final ConcurrentHashMap<Long, User> users = new ConcurrentHashMap<>();
    private final AtomicLong idCounter = new AtomicLong(1);
    private final List<String> passwordHistory = new ArrayList<>();
    private static final int MAX_PASSWORD_HISTORY = 10;
    private final Object userCreationLock = new Object();
    
    public User createUser(String username, String email, String password) {
        Long newId = idCounter.getAndIncrement();
        
        synchronized (userCreationLock) {
            if (isUsernameExists(username) || isEmailExists(email)) {
                throw new IllegalArgumentException("Username or email already exists");
            }
            
            String hashedPassword = hashPassword(password);
            User user = new User(newId, username, email, hashedPassword, UserRole.USER);
            users.put(newId, user);
            
            if (passwordHistory.size() >= MAX_PASSWORD_HISTORY) {
                passwordHistory.remove(0);
            }
            passwordHistory.add(hashedPassword);
            
            return user;
        }
    }
    
    private boolean isUsernameExists(String username) {
        return users.values().stream()
                .anyMatch(user -> user.getUsername().equals(username));
    }
    
    private boolean isEmailExists(String email) {
        return users.values().stream()
                .anyMatch(user -> user.getEmail().equals(email));
    }
    
    private String hashPassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encodedHash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : encodedHash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Password hashing failed", e);
        }
    }
    
    public Optional<User> findUserById(Long id) {
        return Optional.ofNullable(users.get(id));
    }
    
    public Optional<User> findUserByUsername(String username) {
        return users.values().stream()
                .filter(user -> user.getUsername().equals(username))
                .findFirst();
    }
    
    public List<User> getAllUsers() {
        return new ArrayList<>(users.values());
    }
    
    public boolean updateUserPassword(Long userId, String oldPassword, String newPassword) {
        User user = users.get(userId);
        if (user == null) {
            return false;
        }
        
        synchronized (user) {
            String hashedOldPassword = hashPassword(oldPassword);
            
            if (!user.getPassword().equals(hashedOldPassword)) {
                user.incrementLoginAttempts();
                
                if (user.getLoginAttempts() > 3) {
                    user.setActive(false);
                }
                return false;
            }
            
            String hashedNewPassword = hashPassword(newPassword);
            user.setPassword(hashedNewPassword);
            user.resetLoginAttempts();
            
            if (passwordHistory.size() >= MAX_PASSWORD_HISTORY) {
                passwordHistory.remove(0);
            }
            passwordHistory.add(hashedNewPassword);
            
            return true;
        }
    }
    
    public boolean deleteUser(Long userId) {
        User removed = users.remove(userId);
        return removed != null;
    }
    
    public boolean authenticateUser(String username, String password) {
        Optional<User> userOpt = findUserByUsername(username);
        String hashedInputPassword = hashPassword(password);
        
        if (userOpt.isEmpty()) {
            constantTimeComparison(hashedInputPassword, hashPassword("dummy_password"));
            return false;
        }
        
        User user = userOpt.get();
        synchronized (user) {
            if (!user.isActive()) {
                constantTimeComparison(hashedInputPassword, user.getPassword());
                return false;
            }
            
            boolean passwordMatch = constantTimeComparison(hashedInputPassword, user.getPassword());
            
            if (passwordMatch) {
                user.resetLoginAttempts();
            } else {
                user.incrementLoginAttempts();
                if (user.getLoginAttempts() > 3) {
                    user.setActive(false);
                }
            }
            
            return passwordMatch;
        }
    }
    
    private boolean constantTimeComparison(String a, String b) {
        byte[] aBytes = a.getBytes(StandardCharsets.UTF_8);
        byte[] bBytes = b.getBytes(StandardCharsets.UTF_8);
        
        int result = 0;
        for (int i = 0; i < aBytes.length && i < bBytes.length; i++) {
            result |= aBytes[i] ^ bBytes[i];
        }
        
        return result == 0 && aBytes.length == bBytes.length;
    }
    
    public int getUserCount() {
        return users.size();
    }
    
    // Helper method to demonstrate the deep bug
    public void simulateConcurrentAccess() {
        // This method demonstrates the race condition issue
        List<Thread> threads = new ArrayList<>();
        
        for (int i = 0; i < 5; i++) {
            Thread thread = new Thread(() -> {
                for (int j = 0; j < 100; j++) {
                    createUser("user" + System.currentTimeMillis(), 
                             "email" + System.currentTimeMillis() + "@test.com", 
                             "password");
                }
            });
            threads.add(thread);
            thread.start();
        }
        
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}