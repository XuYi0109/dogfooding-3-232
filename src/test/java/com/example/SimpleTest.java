package com.example;

import com.example.model.User;
import com.example.service.UserService;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class SimpleTest {

    public static void main(String[] args) throws Exception {
        System.out.println("开始执行测试...\n");

        testCreateUser();
        testDuplicateUsername();
        testDuplicateEmail();
        testConcurrentUserCreation();
        testAuthenticateUser();
        testPasswordHashing();

        System.out.println("\n所有测试通过!");
    }

    static void testCreateUser() {
        System.out.println("测试1: 创建用户...");
        UserService service = new UserService();
        User user = service.createUser("testuser", "test@example.com", "password123");

        assert user != null : "用户不应为null";
        assert user.getUsername().equals("testuser") : "用户名不匹配";
        assert user.getEmail().equals("test@example.com") : "邮箱不匹配";
        assert !user.getPassword().equals("password123") : "密码应该被哈希，不应是明文";
        assert user.isActive() : "用户应该处于激活状态";

        System.out.println("  ✓ 创建用户测试通过");
    }

    static void testDuplicateUsername() {
        System.out.println("测试2: 重复用户名检查...");
        UserService service = new UserService();
        service.createUser("uniqueuser", "unique1@example.com", "password123");

        try {
            service.createUser("uniqueuser", "unique2@example.com", "password123");
            assert false : "应该抛出异常，因为用户名已存在";
        } catch (IllegalArgumentException e) {
            System.out.println("  ✓ 重复用户名检查测试通过");
        }
    }

    static void testDuplicateEmail() {
        System.out.println("测试3: 重复邮箱检查...");
        UserService service = new UserService();
        service.createUser("user1", "same@example.com", "password123");

        try {
            service.createUser("user2", "same@example.com", "password123");
            assert false : "应该抛出异常，因为邮箱已存在";
        } catch (IllegalArgumentException e) {
            System.out.println("  ✓ 重复邮箱检查测试通过");
        }
    }

    static void testConcurrentUserCreation() throws InterruptedException {
        System.out.println("测试4: 并发用户创建...");
        UserService service = new UserService();
        int threadCount = 10;
        int usersPerThread = 10;
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            new Thread(() -> {
                try {
                    for (int j = 0; j < usersPerThread; j++) {
                        try {
                            service.createUser(
                                "concurrent_" + threadIndex + "_" + j,
                                "concurrent_" + threadIndex + "_" + j + "@test.com",
                                "password123"
                            );
                            successCount.incrementAndGet();
                        } catch (IllegalArgumentException e) {
                            // 忽略重复错误
                        }
                    }
                } finally {
                    latch.countDown();
                }
            }).start();
        }

        latch.await();

        int expectedCount = threadCount * usersPerThread;
        assert successCount.get() == expectedCount :
            "期望创建 " + expectedCount + " 个用户，实际创建了 " + successCount.get() + " 个";

        System.out.println("  ✓ 并发用户创建测试通过 (创建了 " + successCount.get() + " 个用户)");
    }

    static void testAuthenticateUser() {
        System.out.println("测试5: 用户认证...");
        UserService service = new UserService();
        service.createUser("authuser", "auth@example.com", "password123");

        // 正确的凭据
        assert service.authenticateUser("authuser", "password123") :
            "正确的凭据应该认证成功";

        // 错误的密码
        assert !service.authenticateUser("authuser", "wrongpassword") :
            "错误的密码应该认证失败";

        // 不存在的用户
        assert !service.authenticateUser("nonexistent", "password123") :
            "不存在的用户应该认证失败";

        System.out.println("  ✓ 用户认证测试通过");
    }

    static void testPasswordHashing() {
        System.out.println("测试6: 密码哈希验证...");
        UserService service = new UserService();
        User user = service.createUser("hashuser", "hash@example.com", "mypassword");

        String hashedPassword = user.getPassword();

        // 验证密码不是明文
        assert !hashedPassword.equals("mypassword") : "密码不应以明文存储";

        // 验证密码哈希长度合理（Base64编码的SHA-256应该是44字符）
        assert hashedPassword.length() > 20 : "哈希密码长度应该大于20";

        // 验证认证时使用哈希比较
        assert service.authenticateUser("hashuser", "mypassword") :
            "使用原始密码应该能认证成功";

        System.out.println("  ✓ 密码哈希验证测试通过");
    }
}
