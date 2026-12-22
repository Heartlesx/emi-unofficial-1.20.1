# 搜索改为串行（修复拼音搜索并发报错）

## 现象

- 在 EMI 搜索框里打字，日志刷 `Error when attempting to search:`（`Sky of Grind` 一次 2.5 小时的会话里 2135 条），堆栈是 `dev.emi.emi.search.NameQuery` / `TooltipQuery` / `AliasQuery` → `me.towdium.jecharacters.utils.FakeArray` → pinin 的 `Accelerator`。
- 异常类型：`NullPointerException`（`IndexSet$Storage` 的 `data` 为 null）、`StringIndexOutOfBoundsException`、`ArrayIndexOutOfBoundsException`、`IndexOutOfBoundsException`。
- 报错的那一次搜索结果不会更新：`SearchWorker` 捕获异常后直接结束，`compiledQuery` 和结果列表都不刷新，看起来像搜索卡住不动。

## 原因

- EMI 每次查询都新建一个 `SearchWorker` 线程（上游行为，本项目没改过搜索代码）。旧 worker 只在遍历物品阶段每 1024 个检查一次是否已经过期；构造 `CompiledQuery`（也就是所有 `findAll` 发生的地方）没有取消检查，所以打字时多个搜索必然重叠。
- 装了拼音搜索模组 jecharacters 时，它用 coremod 把 `EmiSearch.bake()` 里的 `new SuffixArray()` 换成 `new FakeArray()`。`FakeArray.findAll` 直接调 pinin 的 `TreeSearcher.search`，而 `TreeSearcher` 持有**一个共享的** `Accelerator`（`searchChars` / `searchStr` / `cache` / `provider` 都是可变字段），不是线程局部的。
- 多个线程并发 `findAll` 互相覆盖 `Accelerator` 的状态，就抛出上面那几类异常。
- 对比：pinin 的 `PinIn.contains` 用的是 `ThreadLocal<Accelerator>`，所以 `matchesUnbaked` 那条路是线程安全的，只有 `findAll` 需要串行。
- jecharacters 的配置（`config/jecharacters.toml`）里没有任何“只对某些模组生效”的开关，靠改配置解决不了。

## 处理方式

`xplat/src/main/java/dev/emi/emi/search/EmiSearch.java`：

- 新增一把专用锁 `SEARCH_LOCK`（不用 `EmiSearch.class` 当锁，避免主线程在 `search()` / `apply()` 里被后台搜索堵住）；
- `SearchWorker.run()` 把 `new CompiledQuery(query)` 和 `compiledQuery` 赋值放进锁里；拿到锁后先判断 `this != currentWorker`，已经过期的查询直接返回，不白算。

影响范围：

- 拼音搜索功能不变，搜出来的东西和以前一样。
- 搜索变成排队：同一时刻只有一个查询在跑 `findAll`，结果可能比并发时晚一点；过期查询直接跳过，快速打字不会积压。
- 不锁 `bake()`：重载期间构建的是新数组，赋完值才会被搜。
- 只影响 EMI 自己的搜索；JEI、AE2 终端的拼音搜索不受影响。

## 排错

1. 日志又出现 `Error when attempting to search`：确认实例里装的 EMI JAR 包含本次改动，并确认搜索线程确实在走 `SEARCH_LOCK`。
2. 搜索明显变慢：先确认是不是单个查询本身就慢（例如只敲一个字母、候选特别多），再反馈实测情况调整锁的范围。

## 验证记录

- 已在 `Sky of Grind` 游戏内确认正常（2026-12-22）：打字搜索的速度与改动前一致，`Error when attempting to search` 由 2135 条降到 0。
- `:forge:remapJar` 构建通过（2026-12-22）。
