---
name: code-review
description: >
  代码审查专家技能。对 PR/MR 进行系统性审查，包括安全性、性能、可维护性分析。
  当用户要求 review、审查、代码检查或分析 diff 时自动激活。
license: Apache-2.0
compatibility: Requires git
metadata:
  author: everflow-team
  version: "1.0"
allowed-tools: Bash(git:*) Read
---

# Code Review 技能

## 何时使用
- 用户要求代码审查或 review
- PR/MR 检查
- 代码质量分析
- `git diff` 分析

## 审查流程

1. **获取变更范围**
   ```bash
   git diff --name-only HEAD~1
   # 或指定的 base..head
   ```

2. **按文件类型分组**
   - 源代码变更（逻辑审查）
   - 配置变更（安全审查）
   - 测试变更（覆盖率审查）
   - 文档变更（一致性审查）

3. **逐组审查** — 按以下维度

4. **生成结构化报告**

## 审查维度

### 安全性
- SQL 注入、XSS、CSRF
- 硬编码密钥、token
- 权限控制缺失
- 敏感数据泄露

### 性能
- N+1 查询
- 内存泄漏
- 不必要的计算/IO
- 缺少缓存

### 可维护性
- 命名规范
- 单一职责原则
- 重复代码（DRY）
- 注释和文档

### 正确性
- 边界条件处理
- 并发安全
- 错误处理完整性
- 类型安全

### 测试
- 测试覆盖率
- 边界用例
- Mock 合理性

## 报告格式

```markdown
## 审查总结
- 严重问题: N 个
- 建议改进: N 个
- 优秀实践: N 个

### 🔴 严重问题
1. [file:line] 问题描述
   → 建议修复方案

### 🟡 改进建议
1. [file:line] 建议内容

### 🟢 优秀实践
1. [file:line] 值得肯定的做法
```
