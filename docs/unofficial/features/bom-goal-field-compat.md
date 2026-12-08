# 配方树 MaterialTree.goal 兼容字段

## 背景

「配方树支持多个目标」的改动把 `MaterialTree` 原来的单目标字段 `public MaterialNode goal` 换成了 `public List<MaterialNode> goals`。按原版 EMI 编译的模组（例如 ExtendedAE Plus）会直接读取 `BoM.tree.goal`，JVM 在运行到该行时才解析字段引用，于是打开配方树就抛：

```text
java.lang.NoSuchFieldError: goal
```

## 做法

- `MaterialTree` 恢复 `public MaterialNode goal`，作为兼容别名，始终指向第一个目标。
- 新增 `syncGoalAlias()`，在 `addGoal`、`removeGoal` 以及从存档加载树（`BoM.loadTree`）之后调用，保证 `goal == goals.get(0)`（无目标时为 `null`）。
- 多目标的真实数据仍然只存在 `goals` 里，`goal` 不参与业务逻辑，只供外部模组读取。

## 注意

- 不要因为「字段没人用」而删掉 `goal`，它在 `emi` 仓库里没有引用，但属于对外的二进制兼容面。
- 以后新增会修改 `goals` 的路径时，需要同时调用 `syncGoalAlias()`，否则外部模组读到的第一个目标会过期。
