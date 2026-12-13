# XuanqingFix — 玄青模组服务端修复

一个极简的 Forge Mixin 热修复模组，用于修复**玄青模组（xuanqing）在专用服务器上启动崩溃**的问题。

- 模组 ID：`xuanqingfix`
- 版本：v1.0
- 作者：FuFusuperBa
- 适用：Minecraft 1.20.1 / Forge 47.2.0+
- 许可证：MIT

## 问题背景

玄青模组的方块注册表里混有只在客户端存在的类，在专用服务器（dedicated server）环境下注册方块时会触发客户端类加载，导致服务端在启动阶段直接抛出异常、整张注册表连带失败，服务器起不来。

## 修复原理

通过 Mixin 在服务端侧拦截 `DeferredRegister.register`，把注册过程中可能触发客户端类加载的 `Supplier.get()` 包进 try-catch：

- 客户端：正常注册，行为不变。
- 服务端：单个方块注册失败只记录日志，不再让整个注册表崩溃。

模组本身不含玄青模组的任何代码，只在编译期引用其类签名来校验注入点。

## 两种方案

| 方案 | 类 | 行为 |
| --- | --- | --- |
| A（默认启用） | `XuanqingModBlocksMixin` | 拦截 `DeferredRegister.register`，服务端把 Supplier 包成安全调用；方块仍注册，但客户端专属部分被跳过 |
| B（备选） | `XuanqingModBlocksClinitMixin` | 直接跳过 `XuanqingModBlocks` 的静态初始化；服务端完全没有玄青方块，但绝不崩 |

默认只启用方案 A。若你的 Forge 版本上方案 A 注入失败（日志里出现 `Mixin apply failed`），把 `src/main/resources/mixins.xuanqingfix.json` 的 `mixins` 列表替换为：

```json
"mixins": [
  "XuanqingModBlocksClinitMixin"
]
```

## 安装

1. 服务端安装 Forge 47.2.0 或更高版本。
2. 把 `xuanqingfix-1.0.jar` 放进服务端 `mods/` 目录。
3. 同时把玄青模组本体放进 `mods/`（本模组不包含它）。
4. 启动服务端。

客户端无需安装，本模组只对专用服务器起作用。

## 依赖

- Minecraft 1.20.1
- Forge 47.2.0+
- 玄青模组（xuanqing）1.1.10 —— 需自行获取，见下

## 构建

需要 JDK 17。

```bash
./gradlew build
```

产物位于 `build/libs/xuanqingfix-1.0.jar`。

编译前请把玄青模组的 jar 放进 `libs/` 目录（文件名保持 `xuanqing-<版本>-forge-1.20.1.jar`）。`build.gradle` 用 `compileOnly fileTree(dir: 'libs')` 扫描它，因此该依赖**不会**被打包进产物。

## 关于玄青模组

玄青模组是收费模组，其本体不随本项目分发，也不在本仓库中。本项目只包含修复补丁自身的代码，通过 Mixin 的 `targets` 字符串引用注入目标，不复制、不反编译、不重新分发原模组的任何代码或资源。

## 许可证

MIT。你可以自由使用、修改、再分发本补丁，但请保留作者署名。

## 项目结构

```
src/main/java/com/fufusuperba/xuanqingfix/
├── XuanqingFixMod.java                      模组主类
└── mixin/
    ├── XuanqingModBlocksMixin.java          方案 A：拦截 DeferredRegister
    ├── XuanqingModBlocksClinitMixin.java    方案 B：跳过静态初始化
    └── PlaqueBlockServerMixin.java          服务端牌匾方块兜底处理
src/main/resources/
├── META-INF/mods.toml                       模组描述
├── mixins.xuanqingfix.json                  Mixin 配置
└── pack.mcmeta                              资源包元数据
```