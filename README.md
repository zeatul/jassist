# Jassist

一个基于 IntelliJ Platform 的 IDEA 插件示例项目。

## 功能

- **jassist**：在 Java 文件编辑器右键，点击后弹出模态窗口，显示“欢迎使用 jassist”。
- **jassist: 生成访问器**：在 POJO 类中右键，为当前类的非静态字段生成或刷新 getter/setter。
  - `final` 字段只生成 getter，`static` 字段完全跳过。
  - 基本类型 `boolean` 使用 `is` 前缀，其余使用 `get`。
  - 字段注释（Javadoc、行注释、块注释）会同步到 accessor。
  - 刷新时更新签名、删除失效 accessor，并保留已有方法体。
  - setter 支持 STANDARD（void）、CHAINED（返回 this）、FLUENT（去掉 set 前缀）三种风格；刷新时转换简单 setter，复杂/接口/重写 setter 保持原样。
  - 注解模式默认开启：生成代码带 `@Generated("jassist")`，刷新时注解优先、无注解回退结构判断；Java 8 用 `javax.annotation.Generated`，Java 9+ 用 `javax.annotation.processing.Generated`。
- **jassist: 添加日志变量**：为当前类生成 `private final` 日志字段。
  - `static` 可配置，默认静态。
  - 默认变量名：静态 `LOG`，实例 `log`，可自定义。
  - 支持 SLF4J、Log4j2、Log4j 1.x、Commons Logging、JUL、JBoss Logging，也可输入自定义 qualified name。
  - 根据项目 classpath 过滤不可用类型；全部不可用时菜单置灰。
- **jassist: 生成构造器**：为必需字段生成或刷新构造器。
  - 必需字段：非 `static`、无初始值，且为 `final` 或带非空注解。
  - 保留已有参数顺序，新字段追加到末尾。
  - 支持常见非空注解，引用类型默认生成 `Objects.requireNonNull` 空值检查。
  - 复杂构造器方法体保留，只同步参数和明确赋值。
  - 父类无无参构造器时，唯一匹配自动生成 `super(...)`，否则提示。
  - 构造器签名变化且存在调用点时提示用户。
- **jassist: 生成 Builder**：为当前类生成或刷新静态内部 Builder。
  - 生成 `Builder`、`builder()`、字段 fluent 方法和 `build()`。
  - 字段变化后同步 Builder、构造器和 `build()`。
  - 优先复用匹配的全参构造器，否则生成 protected 全参构造器。
  - 默认生成 `toBuilder()`，可在设置中关闭。
  - 删除字段时清理对应的简单 Builder 成员。

## 环境要求

- JDK 17 及以上（构建时使用 JDK 21 也可以，编译目标为 Java 17）
- 目标 IDE：IntelliJ IDEA 2022.3 及以上（`since-build=223`，不限制最高版本）

## 构建

```bash
./gradlew buildPlugin
```

产物位于 `build/distributions/jassist-1.0.0.zip`。

## 测试

```bash
./gradlew test
```

访问器生成逻辑包含单元测试，覆盖生成、刷新、删除、注释同步、方法体保留、注解标记与注解优先识别、Setter 风格转换、日志变量生成、类型选择、重复添加保护，以及构造器生成、参数顺序、空值检查、父类构造器、Builder 生成、`toBuilder` 和调用点提示。

## 在 IDE 中调试

```bash
./gradlew runIde
```

会启动一个安装了本插件的沙箱 IDEA，打开任意 Java 文件，在编辑器内右键即可看到两个菜单项。

## 本地安装

在 IDEA 中打开 `Settings > Plugins > 齿轮 > Install Plugin from Disk...`，
选择 `build/distributions/jassist-1.0.0.zip`，重启 IDE 后生效。

## 设置

`Settings > Tools > Jassist`，页面分为「生成访问器」「日志变量」「构造器」和「Builder」四个区块：

- `为生成的代码添加 @Generated 注解，并使用注解识别生成代码`，默认开启。
- `Setter 风格`：STANDARD / CHAINED / FLUENT，默认 STANDARD。
- 开关保存在项目级 `.idea/jassist.xml`。
- 开启后，新生成/刷新的标准 accessor 会带 `@Generated("jassist")`，刷新时优先按注解识别；没有注解时仍按方法结构判断。
- 关闭后，不新增注解，回退到方法结构识别。
- 页面底部提供「恢复默认值」按钮，恢复四个区块的默认配置；点击“应用”或“确定”后生效。
- 日志变量设置：
  - `static 日志变量`，默认开启。
  - 变量名，留空时使用 `LOG`（静态）或 `log`（实例）。
  - 日志类型单选，项目缺少依赖的类型会置灰。
  - 支持输入自定义 qualified name。
  - 默认日志类型为 SLF4J，不可用时按优先级回退。
- 构造器设置：
  - `为带非空注解的字段生成空值检查（Objects.requireNonNull）`，默认开启。
- Builder 设置：
  - `生成 toBuilder()`，默认开启。

## 与 Lombok 的关系

jassist 不提供 Lombok 兼容检测，也不读取 Lombok 注解来决定是否跳过生成。

- jassist 面向生成真实源码的项目
- 与 Lombok 混用可能产生重复的 getter/setter/构造器/日志字段
- 如果项目中使用了 Lombok，请在对应类中避免再使用 jassist 生成同类代码

jassist 的定位不是 Lombok 的替代品，而是另一种方案：代码生成结果可见、可审查、可刷新。

## 项目结构

```
build.gradle.kts                                   Gradle 构建脚本（IntelliJ Platform Gradle Plugin 2.x）
gradle.properties                                  插件与目标 IDE 版本配置
src/main/java/com/jassist/action/JassistAction.java 欢迎窗口菜单动作
src/main/java/com/jassist/action/GenerateAccessorsAction.java 生成访问器菜单动作
src/main/java/com/jassist/action/AddLoggerAction.java        添加日志变量菜单动作
src/main/java/com/jassist/action/AddConstructorAction.java   生成构造器菜单动作
src/main/java/com/jassist/action/AddBuilderAction.java       生成 Builder 菜单动作
src/main/java/com/jassist/accessor/AccessorGenerator.java     访问器生成与刷新逻辑
src/main/java/com/jassist/constructor/ConstructorGenerator.java 构造器生成与刷新逻辑
src/main/java/com/jassist/builder/BuilderGenerator.java        Builder 生成与刷新逻辑
src/main/java/com/jassist/logger/LoggerSupport.java           日志变量生成与类型可用性判断
src/main/java/com/jassist/generated/GeneratedCodeSupport.java 生成代码注解标记与识别
src/main/java/com/jassist/settings/JassistSettings.java       项目级设置持久化
src/main/java/com/jassist/settings/SetterStyle.java           Setter 风格枚举
src/main/java/com/jassist/settings/JassistConfigurable.java   设置界面
src/main/java/com/jassist/ui/WelcomeDialog.java     欢迎模态窗口
src/test/java/com/jassist/accessor/AccessorGeneratorTest.java 访问器与日志单元测试
src/test/java/com/jassist/constructor/ConstructorGeneratorTest.java 构造器单元测试
src/test/java/com/jassist/builder/BuilderGeneratorTest.java Builder 单元测试
src/main/resources/META-INF/plugin.xml              插件描述与动作注册
docs/requirements/jassist.md                        需求文档
.opencode/skills/requirements/                      项目级“需求编写”Skill
```

## 文档与协作

- 需求文档：`docs/requirements/jassist.md`
- 项目级 Skill：`.opencode/skills/requirements/SKILL.md`，在 OpenCode 中可用 `@requirements` 调用

