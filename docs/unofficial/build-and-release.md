# 构建和 JAR 命名

## 当前目标

- Minecraft：`1.20.1`
- Forge：项目配置中的 Forge Gradle 模块
- Java：JDK 17
- 主输出目录：`forge/build/libs/`

## 构建命令

在 Windows PowerShell 5.1 中，从仓库根目录运行：

```powershell
$env:JAVA_HOME = '<JDK 17 安装目录>'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$env:RELEASE = '1'
.\gradlew.bat :forge:remapJar
```

`RELEASE` 用于让 Gradle 项目版本不附加 `SNAPSHOT`。当前 JAR 文件名由 [forge/build.gradle](../../forge/build.gradle) 的 `remapJar.archiveFileName` 明确设置。

## 命名规则

```text
emi-<EMI版本>-<Minecraft版本>-forge-unofficial.jar
```

当前例子：

```text
emi-1.1.24-1.20.1-forge-unofficial.jar
```

文件名为便于区分非官方包，使用连字符；JAR 内部 `mods.toml` 版本仍按 Gradle 项目版本，例如 `1.1.24+1.20.1+forge`。改版本时不要把文件名变化误认为内部模组版本变化。

## 出问题先看

- 报 `Unsupported class file major version 69`：构建进程用了 Java 25；改用 JDK 17 后重跑。
- 找不到 JAR：确认任务是 `:forge:remapJar`，并检查 `forge/build/libs/`。
- 文件名不符合模板：检查 `forge/build.gradle` 中的 `archiveFileName` 和根目录 `gradle.properties` 的 `mod_version`、`minecraft_version`。
- 游戏仍加载旧版本：检查实例 `mods` 目录中的实际 JAR 文件名和启动日志的 mod 列表。

## 验证

构建成功后确认主 JAR 存在、文件名符合模板；打开 JAR 检查 `META-INF/mods.toml` 中的内部版本。构建任务成功不等于整合包启动验收，游戏内测试结果要单独记录。
