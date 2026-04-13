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

## Bug 修复详情

### Bug 1: 竞态条件 - 用户创建
**位置**: UserService.java:21-34

**问题**: 多线程环境下，多个线程可能同时创建用户，导致重复的用户名或邮箱。虽然ID使用AtomicLong是线程安全的，但检查重复和创建用户的操作不是原子的。

**修复方案**:
- 添加`userCreationLock`对象作为同步锁
- 将重复性检查和用户创建放在`synchronized`块中，确保原子性
- 修复代码: UserService.java:27-42

---

### Bug 2: 内存泄漏 - 密码历史记录
**位置**: UserService.java:31,73

**问题**: `passwordHistory`列表无限增长，没有大小限制，长期运行会导致内存溢出。

**修复方案**:
- 添加常量`MAX_PASSWORD_HISTORY = 10`限制最大保存历史密码数量
- 在添加新密码前检查列表大小，超过限制时移除最早的记录
- 修复代码: UserService.java:36-39, 107-110

---

### Bug 3: 安全漏洞 - 密码明文存储
**位置**: UserService.java:25-28

**问题**: 用户密码直接明文存储在内存中，存在严重的安全隐患。

**修复方案**:
- 添加`hashPassword()`方法使用SHA-256算法对密码进行哈希
- 创建用户和更新密码时都先哈希再存储
- 验证密码时也先哈希输入密码再进行比较
- 修复代码: UserService.java:55-69

---

### Bug 4: 数据验证 - 缺少重复性验证
**位置**: UserService.java:24-26

**问题**: 创建用户时没有检查用户名和邮箱是否已存在，导致重复数据。

**修复方案**:
- 添加`isUsernameExists()`和`isEmailExists()`私有方法
- 创建用户前先进行重复性验证，重复时抛出`IllegalArgumentException`
- 修复代码: UserService.java:28-30, 45-53

---

### Bug 5: 深度BUG - 复杂业务逻辑的竞态条件
**位置**: UserService.java:51-76

**问题**: `updateUserPassword`方法中，多线程同时修改同一用户时可能导致状态不一致。

**修复方案**:
- 使用User对象作为锁进行`synchronized`同步
- 确保密码验证、登录尝试计数、用户状态修改、密码更新的原子性
- 所有对User对象的修改都在同步块内完成
- 修复代码: UserService.java:91-113

---

### Bug 6: 时序攻击 - 认证响应时间差异
**位置**: UserService.java:83-105

**问题**: 用户不存在时直接返回false，存在时才进行密码比较，攻击者可以通过响应时间差异推断用户是否存在。

**修复方案**:
- 添加`constantTimeComparison()`方法实现固定时间字符串比较，避免时间差攻击
- 用户不存在时，也执行一次虚拟的密码比较操作
- 用户被禁用时，同样执行密码比较操作
- 确保所有认证路径的执行时间大致相同
- 修复代码: UserService.java:121-162

---

### Bug 7: API信息泄露
**位置**: UserResource.java

**问题**: 
- 返回"User not found"明确告知用户不存在，便于攻击者枚举
- 创建用户时返回完整User对象，包含密码哈希
- 删除/更新失败时的状态码和错误消息泄露信息

**修复方案**:
- 统一错误响应为"Unauthorized"，使用401状态码
- 创建/查询用户时只返回必要的用户信息（不包含密码）
- 模糊化错误信息，不泄露系统内部状态
- 响应中只返回: id, username, email, createdAt, active
- 修复代码: UserResource.java各处

---

### Bug 8: 输入验证
**位置**: UserResource.java

**问题**: 
- 缺少ID参数合法性验证（负数、零）
- 缺少邮箱格式验证
- 缺少密码强度验证
- 用户列表缺少分页，可能返回大量数据

**修复方案**:
- 添加ID校验：必须大于0
- 添加邮箱正则验证
- 添加密码最小长度限制（8位）
- 添加用户名最小长度限制（3位）
- 用户列表接口添加分页参数（page, size）
- 修复代码: UserResource.java各处

---