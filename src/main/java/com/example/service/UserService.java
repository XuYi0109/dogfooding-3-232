package com.example.service;

import com.example.model.User;
import com.example.model.UserRole;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

@ApplicationScoped
public class UserService {

    private final ConcurrentHashMap<Long, User> users = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> usernameIndex = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> emailIndex = new ConcurrentHashMap<>();
    private final AtomicLong idCounter = new AtomicLong(1);
    private final Map<Long, List<String>> userPasswordHistory = new ConcurrentHashMap<>();
    private static final int MAX_PASSWORD_HISTORY_SIZE = 5;

    // 用于保护用户状态更新的读写锁
    private final ReentrantReadWriteLock userLock = new ReentrantReadWriteLock();
    private final ReentrantReadWriteLock.ReadLock readLock = userLock.readLock();
    private final ReentrantReadWriteLock.WriteLock writeLock = userLock.writeLock();

    // FIX 1: 用于同步创建用户操作的锁对象
    private final Object createUserLock = new Object();

    /**
     * FIX 1: 使用synchronized保证整个创建用户操作的原子性
     * 包括ID生成、用户名/邮箱唯一性检查、用户对象创建和索引更新
     * FIX 4: 添加用户名和邮箱的重复性验证
     */
    public User createUser(String username, String email, String password) {
        synchronized (createUserLock) {
            // 验证用户名和邮箱是否已存在
            if (usernameIndex.containsKey(username)) {
                throw new IllegalArgumentException("Username already exists: " + username);
            }
            if (emailIndex.containsKey(email)) {
                throw new IllegalArgumentException("Email already exists: " + email);
            }

            Long newId = idCounter.getAndIncrement();

            // FIX 3: 使用哈希存储密码，而不是明文
            String hashedPassword = hashPassword(password);
            User user = new User(newId, username, email, hashedPassword, UserRole.USER);

            users.put(newId, user);
            usernameIndex.put(username, newId);
            emailIndex.put(email, newId);

            // FIX 2 & 4: 为每个用户单独管理密码历史，限制历史记录大小
            List<String> history = new ArrayList<>();
            history.add(hashedPassword);
            userPasswordHistory.put(newId, history);

            return user;
        }
    }

    public Optional<User> findUserById(Long id) {
        return Optional.ofNullable(users.get(id));
    }

    public Optional<User> findUserByUsername(String username) {
        Long userId = usernameIndex.get(username);
        if (userId != null) {
            return Optional.ofNullable(users.get(userId));
        }
        return Optional.empty();
    }

    public Optional<User> findUserByEmail(String email) {
        Long userId = emailIndex.get(email);
        if (userId != null) {
            return Optional.ofNullable(users.get(userId));
        }
        return Optional.empty();
    }

    public List<User> getAllUsers() {
        return new ArrayList<>(users.values());
    }

    /**
     * FIX 5: 修复复杂业务逻辑中的竞态条件和状态不一致问题
     * 使用读写锁保护用户状态更新
     */
    public boolean updateUserPassword(Long userId, String oldPassword, String newPassword) {
        writeLock.lock();
        try {
            User user = users.get(userId);
            if (user == null) {
                return false;
            }

            // FIX 3: 比较哈希后的密码
            String hashedOldPassword = hashPassword(oldPassword);
            if (!user.getPassword().equals(hashedOldPassword)) {
                user.incrementLoginAttempts();

                if (user.getLoginAttempts() > 3) {
                    user.setActive(false);
                }
                return false;
            }

            // FIX 3: 存储哈希后的新密码
            String hashedNewPassword = hashPassword(newPassword);
            user.setPassword(hashedNewPassword);
            user.resetLoginAttempts();

            // FIX 2 & 4: 管理密码历史，限制大小防止内存泄漏
            List<String> history = userPasswordHistory.computeIfAbsent(userId, k -> new ArrayList<>());
            history.add(hashedNewPassword);
            // 限制历史记录大小
            if (history.size() > MAX_PASSWORD_HISTORY_SIZE) {
                history.remove(0);
            }

            return true;
        } finally {
            writeLock.unlock();
        }
    }

    public boolean deleteUser(Long userId) {
        writeLock.lock();
        try {
            User removed = users.remove(userId);
            if (removed != null) {
                usernameIndex.remove(removed.getUsername());
                emailIndex.remove(removed.getEmail());
                userPasswordHistory.remove(userId);
                return true;
            }
            return false;
        } finally {
            writeLock.unlock();
        }
    }

    /**
     * FIX 6: 修复时序攻击漏洞
     * 使用恒定时间比较密码，确保响应时间不随输入变化
     */
    public boolean authenticateUser(String username, String password) {
        Optional<User> userOpt = findUserByUsername(username);

        // 如果没有找到用户，仍然执行哈希计算以保持恒定时间
        User user = userOpt.orElse(null);

        // 获取存储的密码哈希（如果用户不存在则使用虚拟值）
        String storedHash = user != null ? user.getPassword() : getDummyHash();

        // FIX 6: 恒定时间密码比较
        boolean passwordMatches = constantTimeEquals(hashPassword(password), storedHash);

        if (user == null || !user.isActive()) {
            return false;
        }

        if (passwordMatches) {
            user.resetLoginAttempts();
            return true;
        } else {
            user.incrementLoginAttempts();
            if (user.getLoginAttempts() > 3) {
                user.setActive(false);
            }
            return false;
        }
    }

    public int getUserCount() {
        return users.size();
    }

    /**
     * FIX 3: 密码哈希方法
     * 使用SHA-256加盐哈希存储密码
     */
    private String hashPassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            // 使用固定盐值（生产环境应该使用随机盐值并存储）
            String salt = "fixed_salt_for_demo";
            String saltedPassword = salt + password;
            byte[] hash = digest.digest(saltedPassword.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Failed to hash password", e);
        }
    }

    /**
     * FIX 6: 恒定时间字符串比较，防止时序攻击
     */
    private boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return a == b;
        }
        byte[] aBytes = a.getBytes(StandardCharsets.UTF_8);
        byte[] bBytes = b.getBytes(StandardCharsets.UTF_8);

        int result = 0;
        int length = Math.max(aBytes.length, bBytes.length);

        for (int i = 0; i < length; i++) {
            byte aByte = i < aBytes.length ? aBytes[i] : 0;
            byte bByte = i < bBytes.length ? bBytes[i] : 0;
            result |= aByte ^ bByte;
        }

        return result == 0 && aBytes.length == bBytes.length;
    }

    /**
     * FIX 6: 获取虚拟哈希值，用于用户不存在时的恒定时间比较
     */
    private String getDummyHash() {
        // 返回一个固定的哈希值，用于用户不存在时的比较
        return "dummy_hash_for_timing_attack_prevention";
    }

    // Helper method to demonstrate the deep bug
    public void simulateConcurrentAccess() {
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
