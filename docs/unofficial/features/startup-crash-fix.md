# Forge 启动崩溃修复

## 做什么

避免 Forge 启动早期已加载 `dev.emi.emi.api.EmiPlugin` 时，EMI 的 `GlobalMixin` 因目标类过早加载而让启动直接失败。

日志中的典型关键词：

```text
MixinTargetAlreadyLoadedException
GlobalMixin target dev.emi.emi.api.EmiPlugin was loaded too early
```

## 怎么实现

- `GlobalMixin` 从必需的 `emi.mixins.json` 移到单独的 `emi-global.mixins.json`。
- 新配置设为 `required: false`，Forge 在 [forge/build.gradle](../../../forge/build.gradle) 中注册它。
- EMI 核心 mixin 仍在 [emi.mixins.json](../../../xplat/src/main/resources/emi.mixins.json) 中保持必需。
- 可选配置本身见 [emi-global.mixins.json](../../../xplat/src/main/resources/emi-global.mixins.json)。

## 出问题先看

1. 看当前实例的 `logs/latest.log` 或最新 crash report，确认错误仍指向 `GlobalMixin`，而不是其他 mod 的 mixin。
2. 在日志的 mod 列表确认加载了目标版本的 EMI，并检查 `mods` 目录没有同时放着另一份可加载的 EMI JAR。
3. 检查最终 JAR 清单中的 `MixinConfigs` 是否包含 `emi.mixins.json`、`emi-global.mixins.json` 和 Forge 配置。
4. 确认 `emi-global.mixins.json` 仍为 `required: false`，而核心 `emi.mixins.json` 仍为 `required: true`。

## 验证和限制

- Forge `:forge:remapJar` 已通过；用户报告该修复已在 `Sky of Grind` 正常启动。
- 全局扫描 mixin 可能因目标已提前加载而被跳过。该扫描不是 EMI 核心 mixin；不要为了消除提示而把核心配置改为可选。
- 如果新的日志不再包含上述关键词，应按新错误重新定位，不要默认仍是这个问题。
