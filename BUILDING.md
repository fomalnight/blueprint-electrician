# 构建说明

这个仓库刻意没有接 Gradle：开发时是直接对着本机整合包里的 jar 编译的，编译一次只要一两秒，改完还能热重载进运行中的游戏。下面两种方式任选。

## 方式一：直接 javac（本仓库原本的用法）

需要 JDK 21，以及一份装好 NeoForge 21.1.x + Create 6.0.x + electroenergetics 的客户端。

1. 复制 `javac.args.example` 为 `javac.args`：
   - 把 `<MINECRAFT>` 换成你自己的 `.minecraft` 目录（`libraries` 要在它下面）；
   - 把 `<PROJECT>` 换成仓库根目录，并在 `libs/` 放上 Create 的三个依赖 jar
     （`Registrate-MC1.21-*.jar`、`flywheel-neoforge-*.jar`、`ponder-neoforge-*.jar`，
     它们随 Create / 整合包一起分发，本仓库不含）；
2. 建好输出目录 `build/classes`；
3. 编译、拷资源、打包：

```bash
javac @javac.args
cp -r src/main/resources/* build/classes/
cd build/classes && jar --create --file ../eequickwire-1.1.jar .
```

产物在 `build/eequickwire-1.1.jar`。

> `javac.args` 里的 `-cp` 是 NeoForge / Minecraft / Create / electroenergetics 的 jar 列表，直接从本地 `libraries` 和 `mods` 里取路径即可。

## 方式二：迁到 NeoForge MDK（推荐给想长期维护的人）

1. 用 [NeoForge MDK](https://github.com/neoforged/MDK) 1.21.1 分支生成工程；
2. 把本仓库的 `src/main/java` 与 `src/main/resources` 覆盖进去；
3. 在 `build.gradle` 里补上依赖：`create`、`electroenergetics`（这两个需要手动加 maven 或放 `libs/` 用 `flatDir`）；
4. `./gradlew build`。

## 热重载（开发用，可选）

开发时用 JDI 把改过的类推给运行中的 JVM，不用重启游戏：

- 启动参数加 `-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005`
- 改完代码把 `build/classes` 里的类推到 5005 端口，回游戏按 Esc 关掉界面再打开即可

能热换方法体（数字、逻辑、GUI 画法）；**新增字段/方法/类，或还没被加载过的类，必须重启**。
