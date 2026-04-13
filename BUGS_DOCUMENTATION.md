# Buggy Quarkus Application - Bug 列表（面试官参考答案）

## ⚠️ 重要提示
**此文档仅供面试官参考，请勿向候选人透露！**

## Bug 总览

| 编号 | 类型 | 严重程度 | 位置 | 描述 | 状态 |
|------|------|----------|------|------|------|
| 1 | 竞态条件 | 严重 | UserService.java | 用户ID生成存在竞态条件 | ✅ 已修复 |
| 2 | 内存泄漏 | 严重 | UserService.java | 密码历史记录无限增长 | ✅ 已修复 |
| 3 | 安全漏洞 | 严重 | UserService.java | 密码明文存储 | ✅ 已修复 |
| 4 | 数据验证 | 中等 | UserService.java | 缺少用户名/邮箱重复性验证 | ✅ 已修复 |
| 5 | 深度BUG | 严重 | UserService.java | 复杂业务逻辑中的竞态条件和状态不一致 | ✅ 已修复 |
| 6 | 时序攻击 | 中等 | UserService.java | 认证响应时间差异 | ✅ 已修复 |
| 7 | API信息泄露 | 中等 | UserResource.java | API响应泄露系统内部信息 | ✅ 已修复 |
| 8 | 输入验证 | 轻微 | UserResource.java | 缺少输入参数验证 | ✅ 已修复 |

---

## Bug 修复详细说明

### Bug 1: 用户ID生成竞态条件

**问题描述：**
在多线程环境下，`createUser` 方法中的ID生成和用户存储操作存在竞态条件。虽然 `AtomicLong` 本身是线程安全的，但整个用户创建过程不是原子操作，可能导致数据不一致。

**修复方案：**
```java
private final ReentrantLock userCreationLock = new ReentrantLock();

public User createUser(String username, String email, String password) {
    userCreationLock.lock();
    try {
        // 用户创建逻辑
    } finally {
        userCreationLock.unlock();
    }
}
```

**修复解释：**
使用 `ReentrantLock` 对整个用户创建过程加锁，确保用户ID生成、重复性检查和用户存储作为一个原子操作执行，避免竞态条件。

---

### Bug 2: 密码历史记录内存泄漏

**问题描述：**
`passwordHistory` 列表无限增长，每次添加密码都会增加列表大小，没有限制，可能导致内存溢出。

**修复方案：**
```java
private static final int MAX_PASSWORD_HISTORY = 10;

synchronized (passwordHistory) {
    passwordHistory.add(hashedPassword);
    while (passwordHistory.size() > MAX_PASSWORD_HISTORY) {
        passwordHistory.remove(0);
    }
}
```

**修复解释：**
设置最大历史记录数量限制（10条），当超过限制时移除最早的记录，防止内存无限增长。

---

### Bug 3: 密码明文存储

**问题描述：**
密码以明文形式存储在内存中，存在严重安全风险。如果系统被攻击或内存被转储，攻击者可以直接获取用户密码。

**修复方案：**
```java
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

private boolean verifyPassword(String password, String storedHash) {
    String[] parts = storedHash.split(":");
    if (parts.length != 2) {
        return false;
    }
    byte[] salt = Base64.getDecoder().decode(parts[0]);
    String newHash = hashPassword(password, salt);
    return MessageDigest.isEqual(newHash.getBytes(StandardCharsets.UTF_8), storedHash.getBytes(StandardCharsets.UTF_8));
}
```

**修复解释：**
使用 SHA-256 哈希算法配合随机盐值对密码进行加密存储。盐值确保相同密码产生不同的哈希值，防止彩虹表攻击。使用 `MessageDigest.isEqual` 进行恒定时间比较，防止时序攻击。

---

### Bug 4: 缺少用户名/邮箱重复性验证

**问题描述：**
创建用户时没有检查用户名和邮箱是否已存在，可能导致重复数据。

**修复方案：**
```java
private final ConcurrentHashMap<String, User> usersByUsername = new ConcurrentHashMap<>();
private final ConcurrentHashMap<String, User> usersByEmail = new ConcurrentHashMap<>();

public User createUser(String username, String email, String password) {
    userCreationLock.lock();
    try {
        if (usersByUsername.containsKey(username)) {
            throw new IllegalArgumentException("Username already exists: " + username);
        }
        if (usersByEmail.containsKey(email)) {
            throw new IllegalArgumentException("Email already exists: " + email);
        }
        // 创建用户并更新索引
        usersByUsername.put(username, user);
        usersByEmail.put(email, user);
    } finally {
        userCreationLock.unlock();
    }
}
```

**修复解释：**
添加两个额外的 ConcurrentHashMap 作为索引，分别按用户名和邮箱快速查找用户。在创建用户时检查重复性，如果存在则抛出异常。删除用户时同步更新索引。

---

### Bug 5: 复杂业务逻辑竞态条件

**问题描述：**
`updateUserPassword` 方法中，用户对象的读取和修改没有同步，多线程可能导致状态不一致。例如，一个线程正在验证旧密码时，另一个线程可能已经修改了密码。

**修复方案：**
```java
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
        // ...
        return true;
    }
}
```

**修复解释：**
对用户对象加同步锁，确保密码验证、登录尝试计数和密码更新等操作作为一个原子操作执行，避免状态不一致。

---

### Bug 6: 时序攻击漏洞

**问题描述：**
认证过程中，用户不存在时直接返回，而用户存在时需要验证密码，响应时间差异可被攻击者利用来枚举有效用户名。

**修复方案：**
```java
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
    // ...
}
```

**修复解释：**
当用户不存在时，添加随机延迟（50-100ms），使响应时间与正常认证流程相近，防止攻击者通过响应时间差异判断用户是否存在。同时使用 `MessageDigest.isEqual` 进行恒定时间的密码比较。

---

### Bug 7: API信息泄露

**问题描述：**
API响应中包含敏感信息：
1. 创建用户时返回完整的用户对象（包含密码）
2. 错误消息泄露系统内部信息（如"User not found"）
3. 没有分页，可能返回大量数据

**修复方案：**
```java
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

// 错误响应使用通用消息
return Response.status(Response.Status.NOT_FOUND)
        .entity(createErrorResponse("Resource not found"))
        .build();
```

**修复解释：**
1. 创建 `sanitizeUser` 方法，只返回安全的用户信息，移除密码字段
2. 使用通用错误消息（如"Resource not found"）替代具体信息
3. 添加分页功能，限制每页最大数量

---

### Bug 8: 缺少输入参数验证

**问题描述：**
API端点缺少输入验证：
1. 没有验证用户名长度和格式
2. 没有验证邮箱格式
3. 没有验证密码强度
4. 没有验证ID参数是否有效

**修复方案：**
```java
private static final Pattern EMAIL_PATTERN = Pattern.compile(
    "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
);
private static final int MIN_PASSWORD_LENGTH = 8;
private static final int MAX_PASSWORD_LENGTH = 128;
private static final int MIN_USERNAME_LENGTH = 3;
private static final int MAX_USERNAME_LENGTH = 50;

// 验证用户名
if (trimmedUsername.length() < MIN_USERNAME_LENGTH || trimmedUsername.length() > MAX_USERNAME_LENGTH) {
    return Response.status(Response.Status.BAD_REQUEST)
            .entity(createErrorResponse("Username must be between 3 and 50 characters"))
            .build();
}

// 验证邮箱格式
if (!EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
    return Response.status(Response.Status.BAD_REQUEST)
            .entity(createErrorResponse("Invalid email format"))
            .build();
}

// 验证密码强度
if (request.password.length() < MIN_PASSWORD_LENGTH) {
    return Response.status(Response.Status.BAD_REQUEST)
            .entity(createErrorResponse("Password must be at least 8 characters"))
            .build();
}

// 验证ID参数
if (id == null || id <= 0) {
    return Response.status(Response.Status.BAD_REQUEST)
            .entity(createErrorResponse("Invalid user ID"))
            .build();
}
```

**修复解释：**
1. 添加邮箱格式验证（正则表达式）
2. 添加用户名长度限制（3-50字符）
3. 添加密码长度限制（8-128字符）
4. 添加ID参数验证（必须为正整数）
5. 添加分页参数验证

---

## 修复总结

| Bug编号 | 修复方法 | 关键技术 |
|---------|----------|----------|
| 1 | ReentrantLock加锁 | 并发控制 |
| 2 | 限制历史记录大小 | 内存管理 |
| 3 | SHA-256+盐值哈希 | 密码安全 |
| 4 | ConcurrentHashMap索引 | 数据验证 |
| 5 | synchronized同步块 | 线程安全 |
| 6 | 随机延迟+恒定时间比较 | 防时序攻击 |
| 7 | 数据脱敏+通用错误消息 | 信息安全 |
| 8 | 参数验证+格式校验 | 输入验证 |

---

## 修复日期
2026-04-13
