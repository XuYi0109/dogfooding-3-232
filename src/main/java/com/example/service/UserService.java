package com.example.service;

import com.example.model.User;
import com.example.model.UserRole;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

@ApplicationScoped
public class UserService {
    
    private final ConcurrentHashMap<Long, User> users = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, User> usersByUsername = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, User> usersByEmail = new ConcurrentHashMap<>();
    private final AtomicLong idCounter = new AtomicLong(1);
    private final List<String> passwordHistory = new ArrayList<>();
    private static final int MAX_PASSWORD_HISTORY = 10;
    private final ReentrantLock userCreationLock = new ReentrantLock();
    private final SecureRandom secureRandom = new SecureRandom();
    
    private String hashPassword(String password, byte[] salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Failed to hash password", e);
        }
    }
    
    private String hashPassword(String password) {
        byte[] salt = new byte[16];
        secureRandom.nextBytes(salt);
        return hashPassword(password, salt);
    }
    
    private boolean verifyPassword(String password, String storedHash) {
        String[] parts = storedHash.split(":");
        if (parts.length != 2) {
            return false;
        }
        byte[] salt = Base64.getDecoder().decode(parts[0]);
        String newHash = hashPassword(password, salt);
        return MessageDigest.isEqual(newHash.getBytes(StandardCharsets.UTF_8), storedHash.getBytes(StandardCharsets.UTF_8));
    }
    
    public User createUser(String username, String email, String password) {
        userCreationLock.lock();
        try {
            if (usersByUsername.containsKey(username)) {
                throw new IllegalArgumentException("Username already exists: " + username);
            }
            if (usersByEmail.containsKey(email)) {
                throw new IllegalArgumentException("Email already exists: " + email);
            }
            
            Long newId = idCounter.getAndIncrement();
            String hashedPassword = hashPassword(password);
            
            User user = new User(newId, username, email, hashedPassword, UserRole.USER);
            
            users.put(newId, user);
            usersByUsername.put(username, user);
            usersByEmail.put(email, user);
            
            synchronized (passwordHistory) {
                passwordHistory.add(hashedPassword);
                while (passwordHistory.size() > MAX_PASSWORD_HISTORY) {
                    passwordHistory.remove(0);
                }
            }
            
            return user;
        } finally {
            userCreationLock.unlock();
        }
    }
    
    public Optional<User> findUserById(Long id) {
        return Optional.ofNullable(users.get(id));
    }
    
    public Optional<User> findUserByUsername(String username) {
        return Optional.ofNullable(usersByUsername.get(username));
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
            if (!verifyPassword(oldPassword, user.getPassword())) {
                user.incrementLoginAttempts();
                
                if (user.getLoginAttempts() > 3) {
                    user.setActive(false);
                }
                return false;
            }
            
            String hashedNewPassword = hashPassword(newPassword);
            user.setPassword(hashedNewPassword);
            user.resetLoginAttempts();
            
            synchronized (passwordHistory) {
                passwordHistory.add(hashedNewPassword);
                while (passwordHistory.size() > MAX_PASSWORD_HISTORY) {
                    passwordHistory.remove(0);
                }
            }
            
            return true;
        }
    }
    
    public boolean deleteUser(Long userId) {
        User removed = users.remove(userId);
        if (removed != null) {
            usersByUsername.remove(removed.getUsername());
            usersByEmail.remove(removed.getEmail());
            return true;
        }
        return false;
    }
    
    public boolean authenticateUser(String username, String password) {
        Optional<User> userOpt = findUserByUsername(username);
        if (userOpt.isEmpty()) {
            try {
                Thread.sleep(50 + secureRandom.nextInt(50));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
        
        User user = userOpt.get();
        if (!user.isActive()) {
            return false;
        }
        
        if (verifyPassword(password, user.getPassword())) {
            synchronized (user) {
                user.resetLoginAttempts();
            }
            return true;
        } else {
            synchronized (user) {
                user.incrementLoginAttempts();
                if (user.getLoginAttempts() > 3) {
                    user.setActive(false);
                }
            }
            return false;
        }
    }
    
    public int getUserCount() {
        return users.size();
    }
    
    public void simulateConcurrentAccess() {
        List<Thread> threads = new ArrayList<>();
        
        for (int i = 0; i < 5; i++) {
            Thread thread = new Thread(() -> {
                for (int j = 0; j < 100; j++) {
                    try {
                        createUser("user" + System.currentTimeMillis(), 
                                 "email" + System.currentTimeMillis() + "@test.com", 
                                 "password");
                    } catch (IllegalArgumentException e) {
                        // Username/email already exists, ignore
                    }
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
