# RSLV

Velocity 代理端的**正版 + LittleSkin 双登录**插件：接管登录鉴权，把在线档案（Mojang / LittleSkin UUID）
映射为游戏内档案，并保证玩家进入子服时使用的是**登录服务器返回的 UUID**。

- 适配 Velocity 4.2.x / 4.3.x / 4.4.x（同一份 jar，运行时能力探测）
- 适配 Minecraft 1.7.2 ~ 26.4.x（含 26.4 / 26.4.1 的新 key exchange 登录流程）
- 后端 Paper / Folia 26.x 可直接使用

---

## 目录

- [功能](#功能)
- [环境要求](#环境要求)
- [安装](#安装)
- [配置](#配置)
- [指令与权限](#指令与权限)
- [数据库](#数据库)
- [登录流程](#登录流程)
- [UUID 规则](#uuid-规则)
- [兼容性与注意事项](#兼容性与注意事项)
- [构建](#构建)
- [模块结构](#模块结构)
- [常见问题](#常见问题)
- [许可](#许可)

---

## 功能

| 功能 | 说明 |
| --- | --- |
| 双登录服务 | 同时支持 Mojang 正版（OFFICIAL）与 LittleSkin（LITTLESKIN），可在 `services/` 下按需增加/删除 |
| 档案映射 | 在线档案 → 游戏内档案一一绑定并写入数据库，换名字/换服务不会丢档 |
| 重名处理 | 游戏内名称被占用时自动补数字（`Steve` → `Steve1`），可用 `nameCorrect` 关闭 |
| 自动改名 | 在线档案改名后自动释放旧名并占用新名（`autoNameChange`） |
| 名称正则 | 用 `nameAllowedRegular` 限制可登录的用户名 |
| 欢迎消息 | 登录成功后提示通过哪个服务、当前游戏内档案是谁（`welcomeMsg`） |
| 强制登录 | 未经过 RSLV 鉴权的玩家直接踢出（`forceUseLogin`） |
| 数据库 | H2（默认，免安装）或 MySQL；自动建表，并自动从 v2 表迁移数据 |
| 指令 | `/rslv reload`、`/rslv info [玩家]` |
| 配置热重载 | `/rslv reload` 或重启均不覆盖用户已修改的配置文件 |
| 安全关闭 | 先停异步调度并等待任务、再回写配置、最后释放数据库连接池 |
| 外置登录兼容 | 默认屏蔽第三方玩家带来的 profile public key，解决 Paper 26.x 的 `Invalid signature for profile public key` |

---

## 环境要求

- **Velocity 4.2.0 及以上**（4.4.1-SNAPSHOT 实测通过）
- **Java 25**
- 代理端 `velocity.toml`：
  - `online-mode = true`（RSLV 会检查，离线模式会拒绝启动）
  - `force-key-authentication = false`（使用 LittleSkin 时必须）
  - `player-info-forwarding-mode = "modern"`
  - `forwarding-secret-file` 指向的密钥必须与后端一致
- 子服（Paper / Folia）：
  - `online-mode = false`
  - `enforce-secure-profile = false`
  - `config/paper-global.yml` → `proxies.velocity.enabled: true`、`online-mode: true`、`secret` 与代理一致
  - 建议 `server-ip = 127.0.0.1`，只允许代理连接后端端口

---

## 安装

1. 把 `RSLV-Velocity-1.0-SNAPSHOT.jar` 放进代理的 `plugins/` 目录；
2. 启动一次代理，生成 `plugins/RSLV/`（旧版本的 `plugins/rslv/` 会在启动时自动改名迁移）：

   ```
   plugins/RSLV/
   ├── config.yml            主配置
   ├── message.properties    消息文本
   ├── services/
   │   ├── official.yml      正版登录
   │   └── littleskin.yml    LittleSkin 登录
   ├── lib/                  运行时依赖（首次启动自动下载）
   ├── tmp/                  临时文件
   └── RSLV.mv.db            H2 数据库（使用 MySQL 时不生成）
   ```

3. 按需修改配置，`/rslv reload` 或重启代理生效。

> 首次启动会从 Maven 仓库下载运行时依赖（H2、HikariCP、configurate、okhttp 等）到 `plugins/RSLV/lib/`，
> 请确保代理可以访问网络。下载失败会在控制台给出明确错误。

---

## 配置

### config.yml

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `debug` | `false` | 把所有 DEBUG 日志提升为 INFO，排查登录问题时可临时打开 |
| `welcomeMsg` | `true` | 登录成功后发送欢迎消息 |
| `forceUseLogin` | `true` | 未通过 RSLV 鉴权的玩家踢出；设为 `false` 则只记录警告 |
| `nameAllowedRegular` | `'^[0-9a-zA-Z_]{3,16}$'` | 用户名正则，留空则不校验 |
| `nameCorrect` | `true` | 游戏内名称冲突时自动补数字 |
| `autoNameChange` | `true` | 在线档案改名后自动释放旧名 |
| `stripThirdPartyProfileKey` | `true` | 屏蔽外置登录玩家的 profile public key（见[兼容性](#兼容性与注意事项)） |
| `sql.backend` | `'H2'` | `H2` 或 `MYSQL` |
| `sql.ip` / `sql.port` | `127.0.0.1` / `3306` | MySQL 地址与端口 |
| `sql.username` / `sql.password` | `root` / `root` | MySQL 账号 |
| `sql.database` | `rslogin` | MySQL 库名 |
| `sql.tablePrefix` | `rslogin` | 表前缀，实际表名为 `前缀_user_data_v3` 等，**改动会导致数据“消失”** |
| `sql.connectUrl` | `''` | 高级项，自定义 JDBC URL；留空使用内置默认值 |

> 已删除的旧配置项（`initUUID`、`confirmCommandValidTimeMills`、`linkAcceptValidTimeMills`、`mapper.yml`）
> 不再读取；出现 `initUUID` 时启动会给出警告并忽略。

### services/*.yml

`services/` 目录下**任意 `*.yml`** 都会被读取，一个文件一个登录服务。
同一 `serviceType` 只允许存在一个，`id` 不允许重复。

| 键 | 说明 |
| --- | --- |
| `id` | 服务唯一 ID，`0`–`127` |
| `name` | 显示名称，会出现在欢迎消息与 `/rslv info` 中 |
| `serviceType` | `OFFICIAL`（Mojang 正版）或 `LITTLESKIN` |
| `initNameFormat` | 游戏内名称格式，`{name}` 会被替换为登录名；默认 `'{name}'` |
| `yggdrasilAuth.trackIp` | 是否向会话服务器提交玩家 IP，通常 `false` |
| `yggdrasilAuth.timeout` | 会话校验请求超时（毫秒） |
| `yggdrasilAuth.official.sessionServer` | 正版会话服务器，默认 `https://sessionserver.mojang.com` |
| `yggdrasilAuth.littleSkin.apiRoot` | LittleSkin API 根地址，默认 `https://littleskin.cn/api/yggdrasil` |

### message.properties

所有提示文本都在这里，支持 `§` 颜色码，例如：

```properties
auth_validate_failed_username_repeated=§8[§b§lRSLV§8]§r§c这个名字已经被占用了，请更换后重试。
```

文件里缺失的键会在启动时自动补齐，可以放心删改不需要的文本。

---

## 指令与权限

| 指令 | 权限 | 说明 |
| --- | --- | --- |
| `/rslv reload`（别名 `/rsl reload`） | `command.RSLV.reload` | 重新加载配置与消息 |
| `/rslv info` | `command.RSLV.current.oneself` | 查看自己的登录身份 |
| `/rslv info <玩家>` | `command.RSLV.current.other` | 查看指定在线玩家的登录身份 |
| Tab 补全 | `command.RSLV.tab.complete` | 是否允许补全 |

`/rslv info` 输出示例：

```
玩家 (Chosen_1st)[506cb6ae-…] 的登录方式是 LittleSkin(sid = 1) 原始身份为 (Chosen_1st)[506cb6ae-…]
```

**核对 UUID 是否一致**：`online_uuid`（登录服务器返回）应与玩家游戏内 UUID 相同。

---

## 数据库

| 表 | 字段 | 说明 |
| --- | --- | --- |
| `{prefix}_user_data_v3` | `online_uuid`、`service_id`、`online_name`、`in_game_profile_uuid` | 在线档案与服务绑定关系 |
| `{prefix}_in_game_profile_v3` | `in_game_uuid`、`current_username_lower_case`、`current_username_original` | 游戏内档案与当前占用的名称 |

- 首次启动自动建表；检测到旧版 `*_v2` 表且新表为空时会自动迁移。
- 修改 `tablePrefix` 等于换一套新表，旧玩家会被当成新玩家处理。

---

## 登录流程

```
客户端 ── ServerLogin ──► Velocity
                          │  PreLoginEvent → 下发 EncryptionRequest
客户端 ── EncryptionResponse ──► RSLV 接管
                          │  ├─ MC 26.4+：交给 Velocity 做 key exchange（SessionKeys）
                          │  └─ 旧客户端：RSA 校验 + 共享密钥
                          │  RSLV 鉴权：按服务顺序 hasJoined（正版 / LittleSkin）
                          │  本地校验：名称正则 → 同步在线档案 → 分配/找回游戏内档案
                          │  创建 AuthSessionHandler（档案 = 登录服务器 UUID）
                          │  MC 26.4+：发送 ApplyOptions → 等客户端回执 → 启用会话加密
客户端 ◄──────────────────┘
```

关键点：

- **加密与密钥交换始终由 Velocity 自己完成**，RSLV 只替换“鉴权 + 档案”这一步；
- MC 26.4+ 不再下发非空 verify token，RSLV 不会因此拒绝登录；
- 新版本协议无需手工维护包 ID 映射：登录注入按协议注册表全量覆盖。

---

## UUID 规则

1. **新玩家**：游戏内 UUID = 登录服务器（Mojang / LittleSkin）返回的 UUID，**绝不生成离线 UUID**；
2. **老玩家**：沿用数据库中已绑定的 UUID，不会因为升级插件而变化（不会丢档）；
3. 旧版本配置里的 `initUUID`（离线 / 随机 UUID）已移除，出现时会警告并忽略；
4. 名称冲突只改**名称**，不改 UUID。

---

## 兼容性与注意事项

### Velocity 版本

同一份 jar 支持 4.2.x / 4.3.x / 4.4.x，启动时会打印能力探测结果：

```
RSLV login bridge: keyExchange=enabled, rsaHandler=native, applyOptions=true
```

- `keyExchange=enabled` 表示识别到 4.4.x 的新登录流程（26.4+ 客户端需要）；
- `rsaHandler=fallback` 表示运行在 4.2 / 4.3（走内置 RSA 兜底路径）。

登录分支**按协议版本**判断（`protocol >= MINECRAFT_26_4`，与 Velocity 自身一致）：
26.3 及以下走 RSA，26.4+ 走 key exchange。打开 `debug: true` 后，每个玩家登录会输出实际走的路径：

```
Login path of Chosen_1st: rsa-native (protocol 1.21.11).
Login path of Chosen_1st: key-exchange (protocol 26.4).
```

### Minecraft 26.4 / 26.4.1 与 Paper 26.x

26.4 起客户端改用 **key exchange** 登录，并且 Paper 会校验客户端带来的 **profile public key**。
`enforce-secure-profile` 在 26.x 只控制“未签名命令”，**不再跳过验签**。

- 正版玩家：key 由 Mojang 签发，正常通过；
- LittleSkin 玩家：LittleSkin 没有 `/publickeys` 端点，客户端带来的 key 不属于该档案，
  后端会以 `Invalid signature for profile public key` 踢人。

因此 RSLV 默认开启 `stripThirdPartyProfileKey`：

1. 登录阶段不把这把外来 key 转发给后端；
2. 玩家进服后，代理侧拦截客户端发往后端的聊天会话公钥包（`ServerboundChatSessionUpdate`）。

代价：外置登录玩家的聊天为**未签名**模式（`enforce-secure-profile=false` 下允许），
不影响聊天、指令与游戏功能。若你的后端已经能信任这把 key（例如自行注入了 authlib），
可以把该项设为 `false` 恢复签名聊天。

### 历史绑定

如果某个玩家在旧版本插件下被分配过离线/随机 UUID，数据库里的绑定会保留。
此时客户端 key 的 profileId 与游戏内 UUID 不一致，可能出现聊天异常；
可对照 `/rslv info` 的 `online_uuid` 与游戏内 UUID，必要时清理该条绑定让玩家按新 UUID 重建
（会丢失该玩家在子服的旧档案数据，操作前请备份）。

---

## 构建

环境：JDK 25 + Gradle 9.6.1（`gradle/wrapper` 已固定版本）。

```bash
# 默认使用 libs/velocity-4.4.1-SNAPSHOT-1.jar 编译
./gradlew build

# 指定其它 Velocity 版本
./gradlew build -PvelocityJar=velocity-4.2.1-SNAPSHOT-32.jar
```

产物：`velocity/build/libs/RSLV-Velocity-1.0-SNAPSHOT.jar`（内含 `RSLV-Core.JarFile`
与 `RSLV-Velocity-Injector.JarFile` 两个嵌套 jar）。

> 编译依赖 `libs/` 下的 Velocity jar（`compileOnly`），请按目标版本放置对应文件。
> Gradle Wrapper 首次运行需要联网下载发行版。

---

## 模块结构

| 模块 | 产物 | 职责 |
| --- | --- | --- |
| `common` | 并入主 jar | 公共 API、嵌套 jar 加载器、运行时依赖下载、调度器 |
| `core` | `RSLV-Core.JarFile` | 鉴权（Yggdrasil）、档案分配、配置、数据库、指令、语言 |
| `velocity-injector` | `RSLV-Velocity-Injector.JarFile` | 登录包注入、加密响应接管、登录桥接 |
| `velocity` | `RSLV-Velocity-1.0-SNAPSHOT.jar` | 插件入口、事件监听、平台实现、聊天会话守卫 |

运行期结构：主 jar 由 Velocity 加载，`PluginLoader` 把两个嵌套 jar 解压到 `plugins/rslv/tmp/`，
用独立类加载器加载，因此 `core` 的依赖不会污染代理本身。

---

## 常见问题

| 现象 | 原因与处理 |
| --- | --- |
| `No EncryptionRequest packet sent yet.`（登录时报 `InvocationTargetException`） | 26.3 及以下被误判成 key exchange（4.4.x 的分支判据问题），已在当前版本修复：改为按协议版本判断 |
| `No EncryptionRequest packet sent yet.` 仅出现在 26.4+ | 服务端没有生成 key exchange 状态（发包顺序异常），把 `debug: true` 的日志发出来定位 |
| 进服 1 秒后被踢：`Invalid signature for profile public key` | 外置登录玩家的 profile key 不被后端信任；保持 `stripThirdPartyProfileKey: true`，重启代理 |
| `Chat disabled due to missing profile public key` | 外置登录的正常表现（未签名聊天），不影响游玩 |
| `The H2 connection pool has been disposed` | 旧版关闭顺序问题，已修复；请确认使用当前版本 |
| 重启后配置被恢复默认 | 旧版 `services/*.yml` 覆盖问题，已修复；当前版本不会覆盖已有文件 |
| 玩家名字后面多了数字 | `nameCorrect` 生效，说明该名称已被其他档案占用 |
| 启动即关闭并提示 offline mode / do not forward | 代理 `online-mode` 必须为 `true`，`player-info-forwarding-mode` 必须为 `modern` |
| 首次启动卡在下载依赖 | 检查代理机器能否访问 Maven 仓库，或手动把依赖放入 `plugins/rslv/lib/` |

排查登录问题时，把 `config.yml` 的 `debug` 设为 `true` 并重启，可以看到注入结果与每个登录阶段。

---

## 许可

[MIT](LICENSE) © 2026 Rain Serenity
