package com.example.service;

import com.example.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

public class UserServiceTest {

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService();
    }

    @Test
    void testCreateUser() {
        User user = userService.createUser("testuser", "test@example.com", "password123");

        assertNotNull(user);
        assertEquals("testuser", user.getUsername());
        assertEquals("test@example.com", user.getEmail());
        assertNotEquals("password123", user.getPassword()); // 密码应该被哈希
        assertTrue(user.isActive());
    }

    @Test
    void testCreateUser_DuplicateUsername() {
        userService.createUser("testuser", "test1@example.com", "password123");

        assertThrows(IllegalArgumentException.class, () -> {
            userService.createUser("testuser", "test2@example.com", "password123");
        });
    }

    @Test
    void testCreateUser_DuplicateEmail() {
        userService.createUser("user1", "test@example.com", "password123");

        assertThrows(IllegalArgumentException.class, () -> {
            userService.createUser("user2", "test@example.com", "password123");
        });
    }

    @Test
    void testConcurrentUserCreation() throws InterruptedException {
        int threadCount = 10;
        int usersPerThread = 10;
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);

        List<Thread> threads = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            Thread thread = new Thread(() -> {
                try {
                    for (int j = 0; j < usersPerThread; j++) {
                        try {
                            userService.createUser(
                                    "user_" + threadIndex + "_" + j,
                                    "email_" + threadIndex + "_" + j + "@test.com",
                                    "password123"
                            );
                            successCount.incrementAndGet();
                        } catch (IllegalArgumentException e) {
                            failCount.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
            threads.add(thread);
            thread.start();
        }

        latch.await();

        // 验证所有用户都创建成功
        assertEquals(threadCount * usersPerThread, successCount.get());
        assertEquals(0, failCount.get());
        assertEquals(threadCount * usersPerThread, userService.getUserCount());
    }

    @Test
    void testAuthenticateUser() {
        userService.createUser("testuser", "test@example.com", "password123");

        // 正确的凭据
        assertTrue(userService.authenticateUser("testuser", "password123"));

        // 错误的密码
        assertFalse(userService.authenticateUser("testuser", "wrongpassword"));

        // 不存在的用户
        assertFalse(userService.authenticateUser("nonexistent", "password123"));
    }

    @Test
    void testUpdateUserPassword() {
        User user = userService.createUser("testuser", "test@example.com", "password123");

        // 更新密码
        boolean success = userService.updateUserPassword(user.getId(), "password123", "newpassword123");
        assertTrue(success);

        // 使用旧密码认证应该失败
        assertFalse(userService.authenticateUser("testuser", "password123"));

        // 使用新密码认证应该成功
        assertTrue(userService.authenticateUser("testuser", "newpassword123"));
    }

    @Test
    void testUpdateUserPassword_WrongOldPassword() {
        User user = userService.createUser("testuser", "test@example.com", "password123");

        // 使用错误的旧密码更新
        boolean success = userService.updateUserPassword(user.getId(), "wrongpassword", "newpassword123");
        assertFalse(success);

        // 原密码仍然有效
        assertTrue(userService.authenticateUser("testuser", "password123"));
    }

    @Test
    void testAccountLockout() {
        User user = userService.createUser("testuser", "test@example.com", "password123");

        // 连续4次失败登录
        for (int i = 0; i < 4; i++) {
            userService.authenticateUser("testuser", "wrongpassword");
        }

        // 账户应该被锁定
        assertFalse(userService.authenticateUser("testuser", "password123"));
    }

    @Test
    void testFindUserByUsername() {
        userService.createUser("testuser", "test@example.com", "password123");

        var userOpt = userService.findUserByUsername("testuser");
        assertTrue(userOpt.isPresent());
        assertEquals("testuser", userOpt.get().getUsername());

        var nonExistentOpt = userService.findUserByUsername("nonexistent");
        assertFalse(nonExistentOpt.isPresent());
    }

    @Test
    void testDeleteUser() {
        User user = userService.createUser("testuser", "test@example.com", "password123");

        boolean deleted = userService.deleteUser(user.getId());
        assertTrue(deleted);

        var userOpt = userService.findUserById(user.getId());
        assertFalse(userOpt.isPresent());

        // 删除不存在的用户应该返回false
        assertFalse(userService.deleteUser(999L));
    }
}
