# Jassist IDEA 插件基础功能

| 项目 | 内容 |
| --- | --- |
| 文档编号 | REQ-DOC-001 |
| 版本 | v1.9 |
| 状态 | 已实现 |
| 作者 | jassist |
| 更新日期 | 2026-12-14 |
| 关联需求 | 无 |

## 1. 背景与问题

日常开发中需要一个可扩展的 IDEA 辅助插件入口，用于后续承载代码辅助能力。当前项目为空目录，需要先搭建一个可构建、可安装、可运行的最小插件工程，验证从菜单入口到界面交互的完整链路。

在此基础上，为 POJO 类增加访问器生成能力：用户定义或修改字段后，通过右键菜单同步生成、更新或删除 getter/setter，减少重复的样板代码。

生成代码需要可追踪：新增项目级开关（默认启用），启用后为生成的 accessor 添加官方 `@Generated` 注解，并在刷新时优先按注解识别生成代码；未启用或未加注解时，继续使用方法结构判断。

另外新增“添加日志变量”入口：为当前类生成 `private final` 日志字段，支持静态/实例、多种日志框架、自定义类型和变量名，并根据项目依赖过滤不可用类型。

新增“生成构造器”入口：为必需字段生成或刷新构造器，保持已有参数顺序、新字段追加，保留复杂方法体，并在签名变化或父类构造器无法唯一匹配时提示用户。

访问器支持 setter 风格配置：标准、链式和 fluent；刷新时转换简单的已有 setter，复杂或重写 setter 保持原样。

新增 Builder 生成与刷新：为当前类生成静态内部 Builder、链式字段方法、`builder()` 工厂和 `build()`，字段变化后同步更新。

## 2. 目标与非目标

### 2.1 目标

- 提供可用的 Gradle 插件工程，构建产物可直接安装到 IDEA。
- 在 Java 文件的编辑器右键菜单中提供 `jassist` 入口。
- 点击入口后弹出模态窗口，展示“欢迎使用 jassist”。
- 插件兼容 IntelliJ IDEA 2022.3 及以上版本。
- 在 Java POJO 类的右键菜单中提供 `jassist: 生成访问器` 入口。
- 根据当前类字段自动生成、刷新和清理 getter/setter，并保留已有方法体。
- 提供项目级注解开关（默认启用），启用后生成代码带 `@Generated("jassist")`，并按注解优先识别生成代码。
- 在 Java 类右键菜单中提供 `jassist: 添加日志变量`，按配置生成 `private final` 日志字段。
- 日志类型、静态性、变量名可配置，并根据项目依赖过滤不可用类型。
- 在 Java 类右键菜单中提供 `jassist: 生成构造器`，为必需字段生成或刷新构造器。
- 构造器刷新保留已有参数顺序，新字段追加到末尾，支持非空注解与空值检查。
- setter 支持 STANDARD / CHAINED / FLUENT 三种风格，并可在刷新时转换简单 setter。
- 在 Java 类右键菜单中提供 `jassist: 生成 Builder`，生成并刷新静态内部 Builder。

### 2.2 非目标

- 不实现代码补全、代码检查、重构等代码辅助能力。
- 不接入网络服务或 AI 模型。
- 不提供账号体系或云端同步；仅提供本地项目级设置。
- 不覆盖非 Java 文件（Kotlin、XML、Markdown 等）的编辑器菜单。
- 不包含插件市场发布、签名和自动更新流程。
- 不为 `static` 字段生成或维护 getter/setter。
- 不处理父类、子类、其他顶层类、匿名类、接口、枚举、注解和 record 中的字段。
- 不自动修改方法体逻辑，不自动修复方法体中的类型错误。
- 不把 `@Generated` 注解用于运行时逻辑；该注解为 `SOURCE` 保留，仅用于源码标记和工具识别。
- 不自动为无法确定归属的复杂手写方法添加 `@Generated` 注解。
- 不为接口、注解、record、匿名类和枚举添加日志变量。
- 不自动修改项目依赖，也不下载日志框架。
- 不为无法实例化或缺少可用工厂的自定义日志类型生成变量。
- 构造器只生成“必需字段”模式，不生成全字段构造器和无参构造器。
- 不自动修改构造器调用方，只在签名变化且存在调用点时提示。
- 父类没有无参构造器且无法唯一匹配父类构造器时不修改源码，仅提示用户。
- setter 风格转换只处理简单 setter；复杂方法体、接口方法和 `@Override` 方法保持原样。
- 不做 fluent getter；FLUENT 仅影响 setter 命名。
- 不提供 Lombok 兼容检测；与 Lombok 混用可能重复生成 getter/setter/构造器/日志字段。
- Builder 只生成静态内部类，不生成 `@Builder.Default` 或集合专用方法。
- Builder 不支持抽象类、接口、枚举、record、匿名类和非静态内部类。

## 3. 用户与使用场景

| 角色 | 场景 | 期望结果 |
| --- | --- | --- |
| IDEA 用户 | 打开一个 Java 文件，在编辑器中右键 | 菜单中看到 `jassist` 项 |
| IDEA 用户 | 点击 `jassist` | 弹出欢迎窗口，显示“欢迎使用 jassist” |
| IDEA 用户 | 在非 Java 文件中右键 | 菜单中不出现 `jassist` |
| IDEA 用户 | 在 POJO 类中右键，点击 `jassist: 生成访问器` | 为当前类字段生成 getter/setter |
| IDEA 用户 | 修改字段类型或名称后再次点击 | 更新或重建对应的 accessor |
| IDEA 用户 | 删除字段后再次点击 | 删除对应的失效 accessor |
| IDEA 用户 | 默认配置下生成访问器 | 生成方法带 `@Generated("jassist")` |
| IDEA 用户 | 再次点击菜单刷新带注解的代码 | 按注解优先识别、更新或删除 |
| IDEA 用户 | 关闭注解模式 | 不新增注解，按方法结构识别 |
| IDEA 用户 | 在 Java 类中点击添加日志变量 | 生成 `private final` 日志字段 |
| IDEA 用户 | 切换静态日志变量 | 静态时生成 `LOG`，实例时生成 `log` |
| IDEA 用户 | 选择日志类型 | 按所选类型生成对应工厂初始化代码 |
| IDEA 用户 | 项目没有任何日志依赖 | 菜单可见但置灰 |
| IDEA 用户 | 在 Java 类中点击生成构造器 | 为必需字段生成构造器 |
| IDEA 用户 | 字段增加后再次点击 | 保留已有参数顺序，新字段追加 |
| IDEA 用户 | 复杂构造器刷新 | 保留方法体，只同步参数和明确赋值 |
| IDEA 用户 | 构造器签名变化且有调用点 | 修改后提示检查调用方 |
| IDEA 用户 | 父类无无参构造器但唯一匹配 | 自动生成 `super(...)` |
| IDEA 用户 | 父类构造器无法唯一匹配 | 不修改源码，提示用户 |
| IDEA 用户 | 选择 CHAINED setter 风格 | `setXxx` 返回 `this` |
| IDEA 用户 | 选择 FLUENT setter 风格 | 生成 `xxx(...)`，不生成 `setXxx` |
| IDEA 用户 | 已有简单 setter 刷新 | 按当前风格转换 |
| IDEA 用户 | 复杂或重写 setter 刷新 | 保持原样 |
| IDEA 用户 | 在 Java 类中点击生成 Builder | 生成静态内部 Builder 和 `builder()` |
| IDEA 用户 | 字段增加/删除后再次点击 | Builder 字段、方法、构造器和 `build()` 同步 |
| IDEA 用户 | 类中已有非 jassist Builder | 不覆盖，提示用户 |
| 插件开发者 | 执行构建命令 | 得到可分发的插件 ZIP 包 |

## 4. 功能需求

### REQ-001 右键菜单入口

- 优先级：高
- 描述：在 Java 文件的编辑器右键菜单中添加名为 `jassist` 的菜单项。
- 验收标准：
  - [ ] 打开任意 `.java` 文件，在编辑器内右键，菜单中显示 `jassist`。
  - [ ] 菜单项显示在编辑器右键菜单中，不依赖工具栏或其他入口。
  - [ ] 菜单项文字精确为小写 `jassist`。

### REQ-002 仅对 Java 文件显示

- 优先级：高
- 描述：`jassist` 菜单项仅在当前编辑器文件为 Java 文件时可见和可用。
- 验收标准：
  - [ ] 在 `.java` 文件中右键时可见、可点击。
  - [ ] 在 `.kt`、`.xml`、`.md`、`.txt` 等非 Java 文件中右键时不可见。
  - [ ] 在无文件打开、欢迎页或非编辑器区域右键时，不出现该菜单项。

### REQ-003 欢迎模态窗口

- 优先级：高
- 描述：点击 `jassist` 后弹出模态窗口，窗口内容为欢迎信息。
- 验收标准：
  - [ ] 点击菜单项后立即弹出窗口，窗口标题为 `jassist`。
  - [ ] 窗口正文居中显示“欢迎使用 jassist”。
  - [ ] 窗口为模态窗口，未关闭前不能操作主 IDE 窗口。
  - [ ] 点击确定按钮或按 Esc 可以关闭窗口。
  - [ ] 重复点击菜单项可以重复打开窗口，不报错。

### REQ-004 版本兼容

- 优先级：高
- 描述：插件支持 IntelliJ IDEA 2022.3 及以上版本。
- 验收标准：
  - [ ] 插件描述文件声明 `since-build=223`。
  - [ ] 不设置最高版本限制，更新的 IDEA 版本可以安装。
  - [ ] 在 IntelliJ IDEA 2022.3 上安装并重启后，菜单和窗口功能正常。

### REQ-005 构建与分发

- 优先级：中
- 描述：使用 Gradle 管理依赖和构建，生成可分发的插件包。
- 验收标准：
  - [ ] 执行 `./gradlew buildPlugin` 构建成功。
  - [ ] 产物位于 `build/distributions/jassist-1.0.0.zip`。
  - [ ] ZIP 可通过 `Settings > Plugins > Install Plugin from Disk...` 安装。
  - [ ] 安装并重启 IDEA 后，右键菜单功能可用。

### REQ-006 本地调试运行

- 优先级：中
- 描述：开发者可以通过 Gradle 启动带插件的沙箱 IDE 进行调试。
- 验收标准：
  - [ ] 执行 `./gradlew runIde` 能启动沙箱 IDEA。
  - [ ] 沙箱 IDEA 中已自动安装当前插件，可直接验证菜单和窗口。

### REQ-007 访问器生成菜单入口

- 优先级：高
- 描述：在 Java 文件的编辑器右键菜单中新增 `jassist: 生成访问器` 菜单项，用于当前类的字段访问器同步。
- 验收标准：
  - [ ] 光标位于普通 Java 类内部且该类存在非静态字段时，右键菜单显示 `jassist: 生成访问器`。
  - [ ] 菜单项与 `jassist` 欢迎入口同时存在，且仅在编辑器右键菜单中提供。
  - [ ] 当前文件不是 Java 文件、光标不在类内、类中没有可处理字段、类为接口/枚举/注解/record/匿名类时，菜单项不显示。
  - [ ] 只处理光标所在的最内层类，不影响父类、子类或其他顶层类。
  - [ ] 菜单可见性判断在 BGT 执行，不因 EDT 读取 PSI 被平台拒绝而隐藏。

### REQ-008 访问器生成规则

- 优先级：高
- 描述：根据当前类字段的修饰符和类型生成 getter/setter。
- 验收标准：
  - [ ] 每个非 `static` 实例字段生成 `public` getter。
  - [ ] 非 `final` 字段同时生成 `public` setter；`final` 字段只生成 getter。
  - [ ] `static` 字段完全跳过，不生成 getter/setter，也不修改或删除其已有 accessor。
  - [ ] 基本类型 `boolean` 的 getter 使用 `is` 前缀（如 `isActive`），其余类型使用 `get` 前缀（如 `getName`）。
  - [ ] 字段名为 `isActive` 的基本类型 `boolean` 字段生成 `isActive()` 和 `setActive(...)`。
  - [ ] 生成的方法使用字段的真实类型，包含泛型、数组和类型变量。
  - [ ] 字段存在 Javadoc 时，getter 和 setter 复制相同注释；字段使用 `//` 或 `/* */` 注释时转换为 Javadoc 后复制。
  - [ ] 生成 getter 的方法体为 `return field;`，setter 的方法体为 `this.field = field;`。

### REQ-009 刷新与同步

- 优先级：高
- 描述：每次点击菜单都对当前类的全部可处理字段进行一次全量同步，而不是只处理光标所在字段。
- 验收标准：
  - [ ] 已存在同名同参数个数的 accessor 时原地更新，不重复生成。
  - [ ] 字段类型变化时，getter 返回类型和 setter 参数类型同步更新。
  - [ ] 字段名变化后，旧 accessor 被删除，新 accessor 被创建。
  - [ ] 字段被删除后，指向该字段的简单 getter/setter 被删除。
  - [ ] 字段变为 `final` 后，已有 setter 被删除。
  - [ ] 字段变为 `static` 后，不再生成 accessor；已有 accessor 保持不变。
  - [ ] 复杂方法体如果引用了已不存在且与方法名匹配的字段，对应 accessor 被删除；无法确定归属的复杂方法保持不变。
  - [ ] 连续点击两次菜单，方法数量和内容保持稳定（幂等）。
  - [ ] 同步范围仅限当前类，不修改其他类的字段和 accessor。
  - [ ] 启用注解模式时，带 `@Generated("jassist")` 的方法优先按注解判断；无注解方法回退到结构判断。

### REQ-010 保留方法体

- 优先级：高
- 描述：刷新已有 accessor 时，只同步签名和注释，不替换方法体。
- 验收标准：
  - [ ] 已有 getter 包含额外逻辑（如拼接、脱敏、懒加载）时，刷新后方法体保持原样。
  - [ ] 已有 setter 包含校验、转换或其他逻辑时，刷新后方法体保持原样。
  - [ ] 字段类型变化时只更新返回类型/参数类型，不把方法体重写为 `return field;` 或 `this.field = field;`。
  - [ ] 字段注释变化时，accessor 注释同步为最新字段注释。

### REQ-011 撤销与异常安全

- 优先级：中
- 描述：访问器同步应作为一次可撤销操作执行，异常场景不破坏源码。
- 验收标准：
  - [ ] 一次菜单点击产生的全部新增、修改、删除可被一次撤销恢复。
  - [ ] 类中没有可处理字段时点击不产生修改、不抛异常。
  - [ ] 无项目上下文或 PSI 不可用时静默返回，不弹错误窗口。

### REQ-012 生成代码注解标记与识别

- 优先级：高
- 描述：提供项目级开关（默认启用），启用后为生成代码添加官方 `@Generated` 注解，并在刷新时优先使用注解识别生成代码；未启用或没有注解时回退到方法结构判断。
- 验收标准：
  - [ ] 配置项位于 `Settings > Tools > Jassist` 的「生成访问器」区块，默认开启。
  - [ ] 设置页分为「生成访问器」和「日志变量」两个独立区块，注解开关属于「生成访问器」区块。
  - [ ] 开关状态保存在项目级 `.idea/jassist.xml`，重新打开项目后保持；不同项目互不影响。
  - [ ] 已有 `.idea/jassist.xml` 且显式保存为关闭的项目，升级后仍保持关闭，不被默认值覆盖。
  - [ ] 开启后，新生成的 getter/setter 带 `@Generated("jassist")`，并自动添加/缩短 import。
  - [ ] 语言级别为 Java 8 及以下时使用 `javax.annotation.Generated`。
  - [ ] 语言级别为 Java 9 及以上时使用 `javax.annotation.processing.Generated`。
  - [ ] 当前项目 classpath 中不存在对应注解类时不强行添加，降级为无注解生成，不阻塞其他同步逻辑。
  - [ ] 开启后，已有标准 accessor（简单 `return field;` / `this.field = field;` 方法体）在刷新时补加注解；复杂手写方法不补加。
  - [ ] 注解优先：带 `@Generated("jassist")` 的方法按注解判断，即使方法体复杂也能被更新或删除。
  - [ ] 无注解的方法继续按方法结构判断，保持向后兼容。
  - [ ] 关闭注解模式后，不新增注解、不删除已有注解，也不按注解判断。
  - [ ] 重复刷新不会产生重复注解。
  - [ ] 带其他生成器 `@Generated("other")` 的方法不被视为 jassist 生成，也不会被重复添加注解。
  - [ ] `@Generated` 为 `SOURCE` 保留，不进入 class 文件，不影响运行时。
  - [ ] 后续新增生成代码统一复用 `GeneratedCodeSupport`，不各自实现注解判断逻辑。

### REQ-013 日志变量生成

- 优先级：高
- 描述：在 Java 类右键菜单中新增 `jassist: 添加日志变量`，按项目级配置生成日志字段。
- 验收标准：
  - [ ] 菜单项仅在当前文件为 Java、光标位于普通类内部时显示；接口、注解、record、匿名类、枚举中隐藏。
  - [ ] 生成的日志字段始终为 `private final`；是否 `static` 由配置控制，默认 `static`。
  - [ ] 变量名留空时，静态字段默认 `LOG`，实例字段默认 `log`；用户可自定义，非法名称回退到默认值。
  - [ ] 内置日志类型至少包含：SLF4J、Log4j2、Log4j 1.x、Commons Logging、java.util.logging、JBoss Logging。
  - [ ] 默认类型按优先级选择，SLF4J 优先级最高；用户选择的类型可用时以用户选择为准。
  - [ ] 用户选择的类型不可用但存在其他可用类型时，按优先级回退到第一个可用类型。
  - [ ] 内置类型只有在项目 classpath 中同时存在日志类型和对应工厂类时才可选。
  - [ ] 设置界面中不可用的类型置灰并标注“未找到依赖”。
  - [ ] 当前项目没有任何可用日志类型时，右键菜单可见但置灰，不能执行。
  - [ ] 支持自定义 qualified name；自定义类型需存在可用静态工厂方法（`getLogger`/`getLog`/`logger`，接受 `Class`、`String` 或无参）或无参构造器，否则视为不可用。
  - [ ] 初始化表达式按类型生成：SLF4J/Log4j/Commons/JBoss 使用 `Class`，JUL 使用 `Class.getName()`，自定义类型按解析结果生成。
  - [ ] 生成字段自动添加/缩短 import，并插入在当前类第一个成员之前。
  - [ ] 启用注解模式时，日志字段同样添加 `@Generated("jassist")`。
  - [ ] 当前类已存在同名日志字段时不重复添加，并给出提示。
  - [ ] 日志配置保存在项目级 `.idea/jassist.xml`，重新打开项目后保持。
  - [ ] 类型可用性检查为轻量 PSI 类解析，不进行项目级全量扫描；若性能不可接受可降级。

### REQ-014 设置页恢复默认值

- 优先级：中
- 描述：在 `Settings > Tools > Jassist` 提供“恢复默认值”按钮，将同一设置页内的三个区块恢复为默认配置。
- 验收标准：
  - [ ] 设置页底部显示“恢复默认值”按钮。
  - [ ] 点击后，「生成访问器」区块的注解开关恢复为开启。
  - [ ] 点击后，「日志变量」区块恢复为：静态开启、变量名为空、日志类型为默认优先级最高的可用类型（SLF4J 可用时为 SLF4J），自定义类型输入清空。
  - [ ] 点击后，「构造器」区块的空值检查恢复为开启。
  - [ ] 点击按钮只修改界面，不立即持久化；点击“应用”或“确定”后才写入 `.idea/jassist.xml`。
  - [ ] 点击“取消”不改变已保存配置。
  - [ ] 恢复后再次打开设置页，显示默认配置。

### REQ-015 必需字段构造器生成与刷新

- 优先级：高
- 描述：在 Java 类右键菜单中提供 `jassist: 生成构造器`，只生成“必需字段”构造器，并支持字段变化后的刷新。
- 验收标准：
  - [ ] 菜单项仅在 Java 文件、光标位于普通类内部时显示；接口、注解、record、枚举、匿名类中隐藏。
  - [ ] 当前类没有必需字段时菜单可见但置灰。
  - [ ] 必需字段定义为：非 `static`、无初始值，且为 `final` 或带非空注解的字段。
  - [ ] `static` 字段、有初始值的字段不进入构造器。
  - [ ] 构造器可见性为 `public`，参数名与字段名一致，参数类型使用字段真实类型。
  - [ ] 参数顺序：已有构造器保留原有顺序；新字段追加到末尾；不再必需的字段参数被移除。
  - [ ] 空值检查默认开启：带非空注解的引用类型字段在赋值时生成 `Objects.requireNonNull(...)`。
  - [ ] 空值检查可在 `Settings > Tools > Jassist` 的「构造器」区块关闭。
  - [ ] 支持常见非空注解，至少包括 `javax.annotation.Nonnull`、`org.jetbrains.annotations.NotNull`、`lombok.NonNull` 以及简单名称为 `NonNull`/`NotNull`/`Nonnull` 的注解。
  - [ ] 新建构造器生成标准赋值：`this.field = field;`。
  - [ ] 已有简单赋值构造器刷新时重建参数和赋值，保持参数顺序。
  - [ ] 已有复杂方法体刷新时保留用户逻辑，只为新增字段追加赋值；不重写已有复杂语句。
  - [ ] 字段类型变化时更新参数类型；字段改用不同参数名时按现有参数顺序处理。
  - [ ] 已存在同签名构造器时不重复生成，原地同步。
  - [ ] 类中其他手写构造器不被删除；只管理一个构造器。
  - [ ] 优先通过 `@Generated("jassist")` 识别生成构造器；注解模式关闭时按参数名和赋值结构识别。
  - [ ] 注解模式开启时，新生成或简单构造器添加 `@Generated("jassist")`；复杂手写构造器不强制添加。
  - [ ] 父类有无参构造器时，不生成显式 `super(...)`。
  - [ ] 父类没有无参构造器时，如果能唯一匹配父类构造器，自动生成 `super(...)`。
  - [ ] 父类没有无参构造器且无法唯一匹配时，不修改源码，并提示用户手动处理。
  - [ ] 构造器签名变化且存在调用点时，修改完成后提示用户检查调用方。
  - [ ] 连续刷新两次结果稳定，不产生重复构造器或重复参数。
  - [ ] 一次生成/刷新对应一个可撤销命令。

### REQ-016 Setter 风格

- 优先级：中
- 描述：访问器生成支持 STANDARD、CHAINED、FLUENT 三种 setter 风格，并在刷新时转换简单 setter。
- 验收标准：
  - [ ] `Settings > Tools > Jassist` 的「生成访问器」区块提供 Setter 风格下拉框。
  - [ ] 默认风格为 STANDARD；恢复默认值时回到 STANDARD。
  - [ ] STANDARD：生成 `public void setXxx(T value)`。
  - [ ] CHAINED：生成 `public 当前类 setXxx(T value)`，方法体末尾返回 `this`。
  - [ ] FLUENT：生成 `public 当前类 xxx(T value)`，不带 `set` 前缀，方法体末尾返回 `this`。
  - [ ] FLUENT 的布尔字段使用字段名，例如 `isActive(boolean isActive)`；getter 命名不受影响。
  - [ ] 新字段的 setter 按当前风格生成。
  - [ ] 已有简单 setter 在刷新时转换为当前风格：更新方法名、返回类型和方法体。
  - [ ] 已有复杂 setter 保持方法名、返回类型和方法体，仅同步参数类型。
  - [ ] 接口方法、`@Override` 方法、存在父类重写的方法不自动转换。
  - [ ] 转换导致 setter 名称、参数类型或返回类型变化时，提示用户检查调用方。
  - [ ] 注解模式开启时，新生成或转换后的简单 setter 添加 `@Generated("jassist")`。
  - [ ] 刷新和删除逻辑同时识别 `setXxx` 与 fluent 名称，不产生重复 setter。
  - [ ] 连续刷新两次结果稳定。
  - [ ] FLUENT/CHAINED 可能影响 JavaBeans 框架兼容性，设置页需给出说明。

### REQ-017 Builder 生成与刷新

- 优先级：高
- 描述：在 Java 类右键菜单中提供 `jassist: 生成 Builder`，生成静态内部 Builder，并在字段变化后刷新。
- 验收标准：
  - [ ] 菜单项仅在 Java 文件、光标位于支持的类内部时显示。
  - [ ] 支持普通类；接口、注解、枚举、record、匿名类、抽象类和非静态内部类中隐藏。
  - [ ] 当前类没有非静态字段时菜单可见但置灰。
  - [ ] 生成 `public static final class Builder` 静态内部类。
  - [ ] 在外层类生成 `public static Builder builder()`，返回新 Builder。
  - [ ] Builder 为每个非静态字段生成私有字段和 fluent 方法。
  - [ ] Builder fluent 方法返回 `Builder`，方法体赋值后返回 `this`。
  - [ ] Builder 生成 `public 当前类 build()`，按字段顺序调用全参构造器。
  - [ ] 默认生成 `public Builder toBuilder()`，用当前对象字段初始化 Builder。
  - [ ] 可在 `Settings > Tools > Jassist` 的「Builder」区块关闭 `toBuilder()`。
  - [ ] 字段变化后 `toBuilder()` 的字段链同步更新。
  - [ ] 已存在类型和顺序完全匹配的构造器时直接复用，不重复生成。
  - [ ] 不存在匹配构造器时，生成一个 protected 全参构造器。
  - [ ] 已存在 jassist 生成/简单赋值全参构造器时，刷新时原地更新参数和赋值。
  - [ ] 字段新增/删除/类型变化后，Builder 字段、方法、`build()` 和全参构造器同步更新。
  - [ ] 删除字段时清理对应的简单 Builder 字段/方法。
  - [ ] 复杂 `build()` 或 Builder 方法体保持原样，不强行重写。
  - [ ] 已存在同名字段但非 jassist 管理的 `Builder` 类时，不覆盖并提示用户。
  - [ ] 注解模式开启时，Builder 类及生成的全参构造器添加 `@Generated("jassist")`。
  - [ ] 连续刷新两次结果稳定，不产生重复 Builder、方法或构造器。
  - [ ] 一次生成/刷新对应一个可撤销命令。

## 5. 非功能需求

| 类别 | 要求 | 验证方式 |
| --- | --- | --- |
| 兼容性 | IntelliJ IDEA 2022.3（build 223）及以上 | 在 2022.3 安装验证；检查 `plugin.xml` 的 `since-build` |
| 构建环境 | JDK 17 及以上，Gradle Wrapper 8.10.2 | `./gradlew buildPlugin` |
| 性能 | 菜单更新逻辑只做轻量 PSI 定位与字段扫描，不产生明显卡顿 | 打开大文件后右键观察 |
| 日志类型检查 | 仅解析候选日志类型/工厂类，不做项目级全量扫描 | 大项目右键观察菜单响应 |
| 正确性 | 刷新后 accessor 与字段类型、final/static 状态和注释保持一致 | 执行访问器单元测试与手动回归 |
| 配置持久化 | 注解开关保存在项目级 `.idea/jassist.xml`，跨项目隔离 | 重启 IDE 后检查配置 |
| 向后兼容 | 注解模式默认开启；关闭后旧代码继续按结构识别，已保存的关闭配置不被覆盖 | 关闭开关执行全量测试；升级已有项目验证配置保持 |
| 可撤销 | 一次生成/刷新对应一个撤销步骤 | 点击菜单后按一次 Ctrl+Z 验证 |
| 构造器同步 | 保留已有参数顺序，新字段追加，复杂方法体不重写 | 构造器单元测试与手动回归 |
| 调用方提示 | 构造器签名变化且存在调用点时提示用户 | 修改带调用点的构造器验证 |
| 稳定性 | 无项目、无文件、非 Java 文件等场景下不抛异常 | 边界场景手动验证 |
| 网络 | 插件运行时不访问网络 | 断网后验证菜单与窗口 |
| 体积 | 插件包保持轻量，不引入额外运行时依赖 | 检查 `build/distributions` 产物大小 |

## 6. 交互与界面

### 6.1 欢迎窗口

- 入口：编辑器右键菜单 `EditorPopupMenu` 末尾。
- 触发方式：在 Java 文件编辑器中右键，点击 `jassist`。
- 展示内容：
  - 窗口标题：`jassist`
  - 正文：`欢迎使用 jassist`
  - 操作按钮：仅“确定”
- 关闭方式：点击确定、按 Esc、点击窗口关闭按钮。
- 异常提示：当前版本无额外异常提示；缺少项目上下文时静默返回。

### 6.2 生成访问器

- 入口：编辑器右键菜单中的 `jassist: 生成访问器`。
- 触发方式：在 POJO 类内部右键并点击菜单项。
- 处理范围：当前最内层类的全部非静态实例字段。
- 执行结果：新增缺失的 accessor，更新已有 accessor 的签名和注释，删除确定失效的 accessor。
- 交互反馈：不弹窗，直接修改源码；修改作为一个可撤销命令执行。
- 菜单可见性：非 Java 文件、光标不在类内、类无可处理字段、接口/枚举/注解/record/匿名类中隐藏。

### 6.3 设置项

- 入口：`Settings > Tools > Jassist`。
- 页面结构：同一设置页内分为四个独立区块：
  - `生成访问器`：注解开关和 Setter 风格。
  - `日志变量`：静态性、变量名、日志类型和自定义类型。
  - `构造器`：空值检查。
  - `Builder`：是否生成 `toBuilder()`。
- 操作：页面底部提供“恢复默认值”按钮，作用于上述四个区块；点击后仅更新界面，需再点击“应用”或“确定”才持久化。
- 注解配置项：`为生成的代码添加 @Generated 注解，并使用注解识别生成代码`。
- 默认值：开启。
- Setter 风格默认值：STANDARD。
- Setter 风格选项：STANDARD / CHAINED / FLUENT。
- 开启后的注解选择：
  - Java 8 及以下：`javax.annotation.Generated`
  - Java 9 及以上：`javax.annotation.processing.Generated`
- 关闭后的行为：不添加新注解，使用方法结构识别生成代码。
- 持久化：项目级 `.idea/jassist.xml`；已保存的显式配置优先于默认值。

### 6.4 日志变量

- 入口：编辑器右键菜单中的 `jassist: 添加日志变量`。
- 触发方式：在普通 Java 类内部右键并点击菜单项。
- 生成内容：`private final` 日志字段，默认 `private static final`。
- 默认变量名：静态 `LOG`，实例 `log`；可在设置中自定义。
- 默认类型：SLF4J；类型不可用时按优先级回退。
- 可用性：设置界面禁用不可用类型；全部不可用时菜单置灰。
- 重复处理：同名字段已存在时不重复生成，并提示用户。

### 6.5 构造器

- 入口：编辑器右键菜单中的 `jassist: 生成构造器`。
- 触发方式：在普通 Java 类内部右键并点击菜单项。
- 生成内容：必需字段构造器；字段定义为非 `static`、无初始值，且为 `final` 或带非空注解。
- 参数顺序：保留已有构造器参数顺序，新字段追加到末尾。
- 空值检查：默认开启，可在设置中关闭。
- 方法体：简单赋值构造器可重建，复杂构造器保留用户逻辑。
- 父类处理：有无参构造器则不加 `super`；无无参但唯一匹配时自动生成 `super(...)`；否则提示。
- 调用方处理：签名变化且存在调用点时提示，不自动修改调用方。

### 6.6 Builder

- 入口：编辑器右键菜单中的 `jassist: 生成 Builder`。
- 触发方式：在支持的 Java 类内部右键并点击菜单项。
- 生成内容：
  - `public static final class Builder`
  - `public static Builder builder()`
  - 每个非静态字段对应的 Builder 私有字段和 fluent 方法
  - `public 当前类 build()`
  - 默认生成 `public Builder toBuilder()`
  - 必要时生成 protected 全参构造器
- 刷新：字段、类型、构造器、`build()` 和 `toBuilder()` 同步更新；简单旧成员清理。
- 已有非 jassist Builder：不覆盖，提示用户。
- 不提供 `@Builder.Default` 和集合专用方法。

## 7. 边界与异常

| 场景 | 期望行为 |
| --- | --- |
| 未打开项目 | 菜单项不出现；即使触发也不弹出窗口、不报错 |
| 当前文件为非 Java 文件 | 菜单项隐藏 |
| 当前文件只读 | 菜单项正常可用，窗口正常弹出 |
| 同一文件重复点击 | 每次弹出新的模态窗口，关闭后 IDE 状态正常 |
| 多项目窗口 | 在当前项目上下文中弹出窗口 |
| 类中只有 `static` 字段 | `jassist: 生成访问器` 不显示，不生成任何 accessor |
| 类中没有字段 | 菜单项不显示 |
| 字段为 `final` | 只生成/保留 getter，已有 setter 被删除 |
| 字段有自定义复杂 getter/setter | 刷新后方法体保持不变，仅同步签名和注释 |
| 字段改名 | 旧 accessor 删除，按新字段名生成 accessor |
| 字段删除 | 指向该字段的简单 accessor 删除 |
| 光标在嵌套类中 | 只处理该嵌套类，不处理外部类 |
| 类为接口/枚举/注解/record/匿名类 | 菜单项不显示，不修改源码 |
| 字段只有行注释或块注释 | 转换为 Javadoc 后复制到 getter/setter |
| 注解模式开启，生成新 accessor | 添加当前语言级别对应的 `@Generated("jassist")` |
| 注解模式开启，已有简单 accessor | 刷新时补加注解 |
| 注解模式开启，已有复杂手写方法 | 不补加注解，保留方法体 |
| 注解方法引用的字段已删除 | 直接按注解判断并删除，即使方法体复杂 |
| 注解模式关闭 | 不新增/删除注解，回退到结构判断 |
| 项目为 Java 8 | 使用 `javax.annotation.Generated` |
| 项目为 Java 9+ | 使用 `javax.annotation.processing.Generated` |
| 项目 classpath 缺少注解类 | 降级为无注解生成，不抛异常 |
| 已存在 `@Generated("other")` | 不视为 jassist 生成，也不重复添加 |
| 日志字段已存在同名变量 | 不重复添加，提示用户 |
| 项目没有任何日志依赖 | 日志菜单可见但置灰 |
| 所选日志类型依赖缺失 | 设置中置灰；执行时回退到优先级最高的可用类型 |
| 自定义日志类型无工厂/构造器 | 视为不可用，不生成 |
| 日志变量名为空 | 使用默认 `LOG` / `log` |
| 日志变量名非法 | 回退到默认名称 |
| 构造器必需字段为空 | 菜单可见但置灰 |
| 构造器已有同签名 | 不重复生成，原地同步 |
| 构造器参数顺序已存在 | 保留原顺序，新字段追加 |
| 构造器方法体复杂 | 保留用户逻辑，只追加新字段赋值 |
| 父类无无参构造器且唯一匹配 | 自动生成 `super(...)` |
| 父类无无参构造器且无法唯一匹配 | 不修改源码，提示用户 |
| 构造器签名变化且有调用点 | 修改后提示检查调用方 |
| Setter 风格 STANDARD → CHAINED | 简单 setter 返回类型改为当前类并追加 `return this;` |
| Setter 风格 CHAINED → FLUENT | 简单 setter 去掉 `set` 前缀，保留 `return this;` |
| Setter 方法体复杂 | 不自动转换，仅同步参数类型 |
| Setter 是 `@Override`/接口方法 | 不自动改名或改返回类型 |
| FLUENT 布尔字段 | 使用字段名，例如 `isActive(boolean)` |
| Setter 名称/返回类型变化 | 操作后提示检查调用方 |
| 字段变为 static/有初始值 | 从必需字段中移除，刷新时删除参数 |
| Builder 已存在且非 jassist 生成 | 不覆盖，提示 |
| Builder 字段新增/删除 | 同步 Builder 字段、方法和 `build()` |
| Builder 字段类型变化 | 同步 Builder 字段、方法参数和构造器 |
| Builder 复杂方法体 | 保留，不重写 |
| 类为抽象类/非静态内部类 | 不显示 Builder 菜单 |
| 构建机无法访问外网 | 首次构建失败并给出依赖下载错误；依赖已缓存后可离线构建 |

## 8. 依赖与约束

- 运行环境：IntelliJ IDEA Community/Ultimate 2022.3+。
- 构建工具：Gradle 8.10.2 + IntelliJ Platform Gradle Plugin 2.6.0。
- 编译目标：Java 17。
- 依赖模块：`com.intellij.modules.platform`、`com.intellij.modules.java`。
- Java PSI 依赖：`bundledPlugin("com.intellij.java")`，用于解析类、字段、方法和 Javadoc。
- 设置持久化：`PersistentStateComponent` + `.idea/jassist.xml`。
- 注解依赖：Java 8 使用 `javax.annotation.Generated`（JDK 8 自带或 `javax.annotation-api`）；Java 9+ 使用 `javax.annotation.processing.Generated`（JDK 自带）。
- 日志类型：通过 PSI 解析项目 classpath 中的日志类型与工厂类，不内置日志实现。
- 构造器：通过 PSI 解析字段、构造器、非空注解和父类构造器；空值检查使用 `java.util.Objects.requireNonNull`。
- 测试框架：IntelliJ Platform Test Framework + Java 插件测试框架，JUnit 4。
- 已知限制：
  - 当前仅在文件扩展名为 `.java` 时显示菜单，未基于 PSI 语言判断。
  - 未提供图标、国际化资源和自定义命名设置。
  - 未验证 2025.x 以上版本的实际运行效果，仅保证不限制最高版本。
  - 只识别标准 getter/setter 命名（`get`/`is`/`set`），不支持自定义命名。
  - 字段被删除后，无法确认归属的复杂方法会保留，可能需要人工清理。
  - `static` 字段即使带有 accessor 也不参与同步。
  - 构造器仅生成必需字段模式，不生成全字段/无参构造器。
  - 注解模式关闭时，构造器识别依赖参数名和赋值结构，复杂多构造器场景可能需人工确认。
  - 复杂构造器删除字段时只删除明确的 `this.field = param;` 赋值，无法确定归属的语句会保留，可能需要人工处理。
  - 父类构造器仅在唯一匹配时自动生成 `super(...)`，多匹配时提示用户。
  - 不提供 Lombok 兼容检测；与 Lombok 混用可能产生重复代码。

## 9. 验收清单

- [ ] 构建成功并生成 `jassist-1.0.0.zip`
- [ ] IDEA 2022.3 安装成功，重启后插件出现在已安装列表
- [ ] Java 文件右键出现 `jassist` 与 `jassist: 生成访问器`
- [ ] 非 Java 文件右键不出现上述菜单项
- [ ] 点击 `jassist` 后弹出模态窗口，标题与正文正确
- [ ] 确定、Esc、关闭按钮均可关闭窗口
- [ ] 重复打开、无项目、只读文件等边界场景无异常
- [ ] 在 POJO 类中点击生成访问器，非 `static` 字段生成正确的 getter/setter
- [ ] `final` 字段只有 getter；`static` 字段完全跳过
- [ ] 字段注释复制到 getter/setter
- [ ] 自定义方法体在刷新后保持不变
- [ ] 字段类型变化后签名更新，字段删除/改名后失效 accessor 被清理
- [ ] 注解开关默认开启，位置在 `Settings > Tools > Jassist` 的「生成访问器」区块
- [ ] 设置页在同一页面内分为「生成访问器」和「日志变量」两个区块
- [ ] 设置页底部提供「恢复默认值」按钮，恢复后点击应用/确定生效，取消不改变已保存配置
- [ ] 开启后生成的 accessor 带 `@Generated("jassist")`
- [ ] Java 8 使用 `javax.annotation.Generated`，Java 9+ 使用 `javax.annotation.processing.Generated`
- [ ] 注解优先：带注解的复杂 accessor 能被正确更新/删除
- [ ] 无注解代码仍按结构判断
- [ ] 关闭注解模式不新增/删除注解
- [ ] 配置保存在 `.idea/jassist.xml`，重启项目后保持
- [ ] Java 类右键出现 `jassist: 添加日志变量`
- [ ] 默认生成 `private static final LOG`，实例模式生成 `private final log`
- [ ] 变量名可自定义，留空/非法时回退默认值
- [ ] 内置日志类型可用性正确过滤，全部不可用时菜单置灰
- [ ] SLF4J 为默认优先级，所选类型不可用时正确回退
- [ ] 自定义 qualified name 可生成，无法实例化时不生成
- [ ] 日志字段自动 import，且在注解模式下带 `@Generated("jassist")`
- [ ] 同名日志字段不会重复添加
- [ ] Java 类右键出现 `jassist: 生成构造器`
- [ ] 必需字段（final 无初始值、非空注解无初始值）生成构造器
- [ ] static 字段和有初始值字段不进入构造器
- [ ] 参数顺序保留已有，新字段追加到末尾
- [ ] 空值检查默认开启，可在设置中关闭
- [ ] 复杂构造器方法体保留，新字段赋值正确追加
- [ ] 父类无无参构造器时按唯一匹配生成 `super(...)`，无法匹配时提示
- [ ] 构造器签名变化且存在调用点时提示用户
- [ ] 设置页可选择 STANDARD / CHAINED / FLUENT setter 风格
- [ ] CHAINED 生成 `setXxx` 返回 `this`
- [ ] FLUENT 生成 `xxx(...)`，不生成 `setXxx`
- [ ] 已有简单 setter 刷新时按当前风格转换
- [ ] 复杂、接口、`@Override` setter 不自动转换
- [ ] setter 名称/返回类型变化时提示检查调用方
- [ ] Java 类右键出现 `jassist: 生成 Builder`
- [ ] 生成静态内部 Builder、`builder()`、字段方法和 `build()`
- [ ] 默认生成 `toBuilder()`，字段变化后同步更新
- [ ] 可在设置中关闭 `toBuilder()`
- [ ] 优先复用匹配的全参构造器，否则生成 protected 全参构造器
- [ ] 字段新增/删除/类型变化后 Builder 同步更新
- [ ] 复杂 Builder 方法体保留
- [ ] 已有非 jassist Builder 时不覆盖并提示
- [ ] 连续点击两次结果稳定，且一次点击可一次撤销
- [ ] `./gradlew test` 全部通过

## 10. 待确认问题

| 问题 | 影响 | 负责人 | 结论 |
| --- | --- | --- | --- |
| 是否需要插件图标 | 影响菜单与插件列表展示 | | 待定 |
| 是否发布到 JetBrains Marketplace | 影响签名、描述、版本策略 | | 待定 |
| 菜单位置是否固定在菜单末尾 | 影响与其他插件菜单的排序 | | 当前为末尾 |
| 是否需要中英文国际化 | 影响文案与资源结构 | | 待定 |
| 后续功能是否接入 AI 服务 | 影响网络、隐私与依赖设计 | | 待定 |
| 访问器菜单文案 | 影响用户识别 | | 当前为 `jassist: 生成访问器` |
| 基本类型 boolean 的 getter 前缀 | 影响生成的 API 风格 | | 当前使用 `is`，其余使用 `get` |
| 已删除字段的复杂 accessor 如何处理 | 影响删除范围与代码安全 | | 注解模式下删除；非注解模式仅删除可确定归属的方法 |
| 生成的 accessor 可见性 | 影响类 API | | 当前为 `public` |
| 注解开关默认状态 | 影响现有用户行为 | | 默认开启 |
| 注解开关作用范围 | 影响配置共享方式 | | 项目级，存 `.idea/jassist.xml` |
| 注解 value | 影响生成代码识别 | | 固定 `jassist` |
| 复杂手写 accessor 是否补注解 | 影响误标风险 | | 不补，仅标记新生成或标准方法体 |
| 日志变量默认静态性 | 影响生成字段风格 | | 默认 `static` |
| 日志变量默认名称 | 影响可读性 | | 静态 `LOG`，实例 `log` |
| 日志类型默认优先级 | 影响默认生成结果 | | SLF4J > Log4j2 > Log4j 1.x > Commons Logging > JUL > JBoss Logging |
| 所选类型不可用时的行为 | 影响用户体验 | | 回退到优先级最高的可用类型 |
| 自定义日志类型工厂规则 | 影响可生成范围 | | `getLogger`/`getLog`/`logger`，`Class`/`String`/无参，或无参构造器 |
| 日志字段插入位置 | 影响代码布局 | | 当前类第一个成员之前 |
| 构造器生成范围 | 影响功能复杂度 | | 只做必需字段构造器 |
| 构造器参数顺序 | 影响调用方稳定性 | | 保留已有顺序，新字段追加 |
| 构造器非空注解范围 | 影响必需字段识别 | | 支持常见 `NonNull`/`NotNull`/`Nonnull` 注解 |
| 构造器空值检查默认值 | 影响生成代码行为 | | 默认开启 |
| 构造器签名变化处理 | 影响调用方安全 | | 不自动修改调用方，仅提示 |
| 父类构造器匹配策略 | 影响能否自动生成 `super` | | 唯一匹配才自动生成，否则提示 |
| Setter 风格默认值 | 影响生成 API | | STANDARD |
| FLUENT 命名规则 | 影响 API 风格 | | 使用字段名，不做 fluent getter |
| 已有 setter 转换范围 | 影响兼容性 | | 仅简单 setter；复杂/接口/重写跳过 |
| Setter 签名变化处理 | 影响调用方安全 | | 提示用户，不自动修改调用方 |
| Builder 字段来源 | 影响生成范围 | | 所有非静态字段 |
| Builder 构造器来源 | 影响是否改类结构 | | 优先复用匹配构造器，否则生成 protected 全参构造器 |
| Builder 复杂方法体 | 影响代码安全 | | 保留，不强行重写 |
| 已存在非 jassist Builder | 影响覆盖风险 | | 不覆盖，提示用户 |
| Builder 默认高级能力 | 影响功能范围 | | 暂不生成默认值/集合方法 |
| toBuilder 默认生成 | 影响 Builder API | | 默认生成，可在设置中关闭 |

## 变更记录

| 版本 | 日期 | 变更内容 | 作者 |
| --- | --- | --- | --- |
| v1.0 | 2026-12-02 | 依据当前已实现功能编写初稿 | jassist |
| v1.1 | 2026-12-04 | 新增 REQ-007 ~ REQ-011：POJO 访问器生成与刷新需求 | jassist |
| v1.1.1 | 2026-12-05 | 修复 update 在 EDT 读取 PSI 导致访问器菜单不显示 | jassist |
| v1.2 | 2026-12-05 | 新增 REQ-012：生成代码注解标记、项目级开关与注解优先识别 | jassist |
| v1.3 | 2026-12-05 | 新增 REQ-013：日志变量生成、类型配置与依赖可用性过滤 | jassist |
| v1.4 | 2026-12-06 | `@Generated` 注解模式改为默认开启；设置页拆分为「生成访问器」「日志变量」两个区块 | jassist |
| v1.5 | 2026-12-06 | 新增 REQ-014：设置页「恢复默认值」按钮 | jassist |
| v1.6 | 2026-12-08 | 新增 REQ-015：必需字段构造器生成、刷新、空值检查与父类构造器匹配 | jassist |
| v1.7 | 2026-12-08 | 新增 REQ-016：STANDARD / CHAINED / FLUENT setter 风格与简单 setter 转换 | jassist |
| v1.8 | 2026-12-13 | 新增 REQ-017：Builder 生成、刷新、全参构造器复用与成员清理 | jassist |
| v1.9 | 2026-12-14 | Builder 新增 `toBuilder()` 生成与项目级开关 | jassist |

## 附录 A：当前实现对照

| 需求 | 实现位置 |
| --- | --- |
| REQ-001、REQ-002 | `src/main/java/com/jassist/action/JassistAction.java` |
| REQ-003 | `src/main/java/com/jassist/ui/WelcomeDialog.java` |
| REQ-004 | `build.gradle.kts`、`gradle.properties`、`src/main/resources/META-INF/plugin.xml` |
| REQ-005 | `build.gradle.kts` |
| REQ-006 | `build.gradle.kts`（IntelliJ Platform Gradle Plugin 提供 `runIde`） |
| REQ-007、REQ-011 | `src/main/java/com/jassist/action/GenerateAccessorsAction.java` |
| REQ-008、REQ-009、REQ-010 | `src/main/java/com/jassist/accessor/AccessorGenerator.java` |
| REQ-012 配置 | `src/main/java/com/jassist/settings/JassistSettings.java`、`JassistConfigurable.java` |
| REQ-014 恢复默认值 | `src/main/java/com/jassist/settings/JassistConfigurable.java` |
| REQ-012 注解标记/识别 | `src/main/java/com/jassist/generated/GeneratedCodeSupport.java` |
| REQ-013 日志菜单 | `src/main/java/com/jassist/action/AddLoggerAction.java` |
| REQ-013 日志生成 | `src/main/java/com/jassist/logger/LoggerSupport.java` |
| REQ-013 日志配置 | `src/main/java/com/jassist/settings/JassistSettings.java`、`JassistConfigurable.java` |
| REQ-015 构造器菜单 | `src/main/java/com/jassist/action/AddConstructorAction.java` |
| REQ-015 构造器生成 | `src/main/java/com/jassist/constructor/ConstructorGenerator.java` |
| REQ-016 Setter 风格 | `src/main/java/com/jassist/settings/SetterStyle.java`、`AccessorGenerator.java` |
| REQ-017 Builder 菜单 | `src/main/java/com/jassist/action/AddBuilderAction.java` |
| REQ-017 Builder 生成 | `src/main/java/com/jassist/builder/BuilderGenerator.java` |
| REQ-007 ~ REQ-010 测试 | `src/test/java/com/jassist/accessor/AccessorGeneratorTest.java` |
| REQ-012 测试 | `src/test/java/com/jassist/accessor/AccessorGeneratorTest.java` |
| REQ-013 测试 | `src/test/java/com/jassist/accessor/AccessorGeneratorTest.java` |
| REQ-015 测试 | `src/test/java/com/jassist/constructor/ConstructorGeneratorTest.java` |
| REQ-016 测试 | `src/test/java/com/jassist/accessor/AccessorGeneratorTest.java` |
| REQ-017 测试 | `src/test/java/com/jassist/builder/BuilderGeneratorTest.java` |
