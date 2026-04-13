# Buggy Quarkus Application - Bug Documentation

## 项目概述
这是一个基于 Quarkus + Java 的用户管理系统，包含 5 个嵌入式 BUG，其中包含 1 个深度 BUG。项目架构应用 BUG 占比多于 Java 语言层面的 BUG。

## 业务领域
用户管理系统，包含用户创建、认证、密码修改等核心功能。

## 嵌入式 BUG 列表

### BUG 1: 竞态条件 (Race Condition) - 架构应用 BUG

**位置**: 
- `UserService.java` - `createUser` 方法 (第 18 行)
- `SimpleBuggyApp.java` - `createUser` 方法 (第 25 行)

**问题描述**:
在多线程环境下，多个线程可能同时获取相同的用户 ID，导致数据不一致。

**代码示例**:
```java
// 问题代码
Long newId = idCounter.getAndIncrement();
// 在多线程环境下，多个线程可能同时执行这行代码
```

**影响**:
- 用户 ID 重复
- 数据覆盖
- 系统状态不一致

**修复方案**:
```java
// 修复方案 1: 使用同步块
synchronized (this) {
    Long newId = idCounter.getAndIncrement();
    // 创建用户逻辑
}

// 修复方案 2: 使用数据库自增 ID
// 或者使用 UUID 作为主键
```

### BUG 2: 内存泄漏 (Memory Leak) - 架构应用 BUG

**位置**:
- `UserService.java` - `passwordHistory` 列表 (第 15 行)
- `SimpleBuggyApp.java` - `passwordHistory` 列表 (第 14 行)

**问题描述**:
密码历史记录列表没有大小限制，会无限增长，导致内存泄漏。

**代码示例**:
```java
// 问题代码
passwordHistory.add(password);
// 没有大小限制，会无限增长
```

**影响**:
- 内存使用量持续增长
- 最终导致 OutOfMemoryError
- 系统性能下降

**修复方案**:
```java
// 修复方案: 限制密码历史记录大小
private static final int MAX_PASSWORD_HISTORY = 10;

public void addToPasswordHistory(String password) {
    if (passwordHistory.size() >= MAX_PASSWORD_HISTORY) {
        passwordHistory.remove(0); // 移除最旧的记录
    }
    passwordHistory.add(password);
}
```

### BUG 3: 安全漏洞 - 明文密码存储

**位置**:
- `UserService.java` - `createUser` 方法 (第 22 行)
- `SimpleBuggyApp.java` - `createUser` 方法 (第 30 行)

**问题描述**:
密码以明文形式存储，存在严重的安全风险。

**代码示例**:
```java
// 问题代码
User user = new User(newId, username, email, password, UserRole.USER);
// 密码直接存储在用户对象中
```

**影响**:
- 密码泄露风险
- 违反安全最佳实践
- 可能违反数据保护法规

**修复方案**:
```java
// 修复方案: 使用密码哈希
import java.security.MessageDigest;

public String hashPassword(String password) {
    try {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(hash);
    } catch (NoSuchAlgorithmException e) {
        throw new RuntimeException("Password hashing failed", e);
    }
}

// 使用示例
String hashedPassword = hashPassword(password);
User user = new User(newId, username, email, hashedPassword, UserRole.USER);
```

### BUG 4: 数据验证缺失 - 架构应用 BUG

**位置**:
- `UserService.java` - `createUser` 方法 (第 20 行)
- `UserResource.java` - `createUser` 方法 (第 40-60 行)

**问题描述**:
缺少对用户名和邮箱重复性的验证，允许创建重复的用户。

**代码示例**:
```java
// 问题代码
// 没有检查用户名或邮箱是否已存在
User user = new User(newId, username, email, password, UserRole.USER);
```

**影响**:
- 数据不一致
- 业务逻辑错误
- 用户体验差

**修复方案**:
```java
// 修复方案: 添加唯一性验证
public User createUser(String username, String email, String password) {
    // 检查用户名是否已存在
    if (findUserByUsername(username).isPresent()) {
        throw new IllegalArgumentException("Username already exists: " + username);
    }
    
    // 检查邮箱是否已存在
    if (users.values().stream().anyMatch(u -> u.getEmail().equals(email))) {
        throw new IllegalArgumentException("Email already exists: " + email);
    }
    
    // 创建用户逻辑...
}
```

### BUG 5: 深度 BUG - 复杂业务逻辑中的竞态条件和状态不一致

**位置**:
- `UserService.java` - `updateUserPassword` 方法 (第 40-60 行)

**问题描述**:
这是一个深度 BUG，涉及多个并发问题和状态管理错误：
1. 竞态条件：用户对象可能在验证和更新之间被其他线程修改
2. 状态不一致：登录尝试计数和活跃状态的更新没有适当的同步
3. 缺乏事务性：密码更新操作不是原子性的

**代码示例**:
```java
// 问题代码 - 复杂的竞态条件
public boolean updateUserPassword(Long userId, String oldPassword, String newPassword) {
    User user = users.get(userId);
    if (user == null) {
        return false;
    }
    
    // 竞态条件：user 对象可能被其他线程修改
    if (!user.getPassword().equals(oldPassword)) {
        user.incrementLoginAttempts();
        
        // 状态不一致：没有适当的锁管理
        if (user.getLoginAttempts() > 3) {
            user.setActive(false); // 可能与其他操作冲突
        }
        return false;
    }
    
    // 更新密码没有适当的同步
    user.setPassword(newPassword);
    user.resetLoginAttempts();
    
    return true;
}
```

**影响**:
- 数据竞争导致不可预测的行为
- 状态不一致可能导致安全漏洞
- 难以调试和复现
- 系统可靠性严重受损

**修复方案**:
```java
// 修复方案: 使用适当的同步和事务管理
public boolean updateUserPassword(Long userId, String oldPassword, String newPassword) {
    // 方案 1: 使用同步方法
    synchronized (this) {
        User user = users.get(userId);
        if (user == null) {
            return false;
        }
        
        if (!user.getPassword().equals(oldPassword)) {
            user.incrementLoginAttempts();
            if (user.getLoginAttempts() > 3) {
                user.setActive(false);
            }
            return false;
        }
        
        user.setPassword(newPassword);
        user.resetLoginAttempts();
        return true;
    }
}

// 方案 2: 使用数据库事务（如果使用数据库）
@Transactional
public boolean updateUserPassword(Long userId, String oldPassword, String newPassword) {
    // 数据库事务确保原子性
}

// 方案 3: 使用不可变对象模式
public boolean updateUserPassword(Long userId, String oldPassword, String newPassword) {
    return users.computeIfPresent(userId, (id, user) -> {
        if (!user.getPassword().equals(oldPassword)) {
            User updated = user.withIncrementedAttempts();
            if (updated.getLoginAttempts() > 3) {
                return updated.withActive(false);
            }
            return updated;
        }
        return user.withNewPassword(newPassword).withResetAttempts();
    }) != null;
}
```

## 其他发现的 BUG

### BUG 6: 时序攻击漏洞 (Timing Attack)

**位置**: `UserService.java` - `authenticateUser` 方法

**问题描述**: 认证响应时间根据用户是否存在而不同，可能被利用进行时序攻击。

### BUG 7: API 信息泄露

**位置**: `UserResource.java` - 各种端点

**问题描述**: API 响应泄露了系统内部信息，如用户是否存在等。

### BUG 8: 缺乏输入验证

**位置**: `UserResource.java` - 各种端点

**问题描述**: 缺少对输入参数的充分验证。

## BUG 分类统计

| BUG 类型 | 数量 | 占比 |
|---------|------|------|
| 架构应用 BUG | 4 | 80% |
| Java 语言 BUG | 1 | 20% |

**架构应用 BUG**: 竞态条件、内存泄漏、数据验证缺失、深度业务逻辑问题
**Java 语言 BUG**: 主要是安全相关的明文密码存储

## 测试和验证

项目包含一个简单的测试应用 `SimpleBuggyApp.java`，可以演示这些 BUG 的存在和影响。运行方式：

```bash
javac SimpleBuggyApp.java
java SimpleBuggyApp
```

## 总结

这个项目展示了在真实业务系统中常见的多种 BUG 类型，特别是架构层面的问题往往比语言层面的问题更难以发现和修复。深度 BUG 尤其危险，因为它们涉及多个层面的问题组合，可能导致系统性的不可靠性。