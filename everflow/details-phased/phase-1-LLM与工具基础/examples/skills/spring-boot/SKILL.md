---
name: spring-boot
description: >
  Spring Boot 开发专家技能。快速搭建微服务、Controller、Service、Repository。
  当操作 Spring Boot 项目或提到 spring、controller、微服务、@Service 时自动激活。
license: Apache-2.0
compatibility: Requires JDK 17+, Maven or Gradle
metadata:
  author: everflow-team
  version: "1.0"
---

# Spring Boot 开发专家

## 何时使用
- 创建新的 Spring Boot 项目
- 编写 Controller、Service、Repository
- 配置 application.yml
- 处理 Spring 注解和依赖注入
- 操作 `*Controller.java`、`*Controller.kt`、`pom.xml`、`build.gradle.kts` 等文件

## 分层架构

```
Controller → Service → Repository → Entity
    ↓            ↓
  DTO/VO     Domain Model
```

## 项目结构规范

```
src/main/
├── java/com/example/myapp/
│   ├── controller/          # REST 端点 (@RestController)
│   ├── service/             # 业务逻辑 (接口 + Impl)
│   ├── repository/          # 数据访问 (Spring Data JPA)
│   ├── entity/              # JPA 实体 (@Entity)
│   ├── dto/                 # 数据传输对象
│   │   ├── request/         # 请求 DTO
│   │   └── response/        # 响应 DTO
│   ├── config/              # 配置类 (@Configuration)
│   ├── exception/           # 异常处理 (@ControllerAdvice)
│   ├── mapper/              # 对象映射 (MapStruct)
│   └── util/                # 工具类
└── resources/
    ├── application.yml      # 主配置
    ├── application-dev.yml  # 开发环境
    ├── application-prod.yml # 生产环境
    └── db/migration/        # Flyway 迁移脚本
```

## 编码规范

### Controller 层
- 只做参数校验 (`@Valid`) 和请求转发
- 用 `ResponseEntity` 或统一响应包装
- RESTful 路径命名 (`/api/v1/users`)
- 用 `@Tag` 和 `@Operation` 写 OpenAPI 文档

### Service 层
- 接口 + 实现分离 (`UserService` + `UserServiceImpl`)
- 事务注解 `@Transactional` 放在 Service 层
- 领域逻辑不泄漏到 Controller

### Repository 层
- 优先用 Spring Data JPA 查询派生
- 复杂查询用 `@Query` 或 Specification
- 分页用 `Pageable`

### 异常处理
- 统一 `@ControllerAdvice` + `@ExceptionHandler`
- 自定义业务异常继承 `RuntimeException`
- 返回结构化错误响应

## 常用注解速查

| 场景 | 注解 |
|------|------|
| REST 端点 | `@RestController` `@RequestMapping` `@GetMapping` `@PostMapping` |
| 依赖注入 | `@Autowired` `@Service` `@Repository` `@Component` |
| 校验 | `@Valid` `@NotNull` `@NotBlank` `@Size` `@Pattern` |
| 事务 | `@Transactional` `@Transactional(readOnly = true)` |
| 缓存 | `@Cacheable` `@CacheEvict` `@CachePut` |
| 异步 | `@Async` `@EnableAsync` |
| 定时 | `@Scheduled` `@EnableScheduling` |
| 配置 | `@Value` `@ConfigurationProperties` |
| 条件 | `@ConditionalOnProperty` `@ConditionalOnMissingBean` |

## Spring Boot 3.x 新特性
- GraalVM Native Image 支持
- Virtual Threads (`spring.threads.virtual.enabled=true`)
- 声明式 HTTP 客户端 (`@HttpExchange`)
- Observability (Micrometer + OpenTelemetry)
