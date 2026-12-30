# Britannia 1066 · 不列颠1066

一个面向原版 Minecraft Java 客户端的原创中世纪封建社会模拟插件原型。初始版本范围为不列颠群岛，地图和行政层级是独立手绘的近似原型，**不是现有游戏地图或严格的1066年史实复刻**。

![独立制作的原型区域示意图](docs/map-preview.png)

## v0.2.0

- 46个伯爵领、14个公国和4个王国级行政集合；马恩岛、奥克尼及赫布里底有独立区域。
- 默认NPC持有全部头衔，帝国等级已预留但不设置虚构的1066年统一帝国。
- 区域性山地、丘陵、平原、河流、林地与海岸；构建时尝试加入 NOAA ETOPO1 1弧分真实高程格网，无法下载时使用明确标注的区域地形近似模型。现有行政区坐标和手绘海岸仍是近似，并非精确GIS。
- 连通地下洞穴、自然洞口和煤、铜、铁、金、红石、青金石、钻石矿脉。
- 46处伯爵领聚落的原创木石建筑、茅草屋、公共大厅、农田；重点中心采用前征服时期的设防聚落木栅。
- 金币与声望顶部双状态栏；出生地菜单；快捷栏第9格永久绑定的四色模式地图，手持滚轮缩放、右键切换图层。
- 右键宫廷NPC打开54格对话面板，选择领任务、交任务、申请册封、查看经济与内阁。
- 冒险者档案：出身、金币、声望、所在地、头衔。
- 地方宫廷代表、交付物资委托、NPC上级册封；真人领主可册封直属下一级。
- 被剥夺者对新领主和上级产生负面好感；城堡旧授权及旧内阁、守卫指令失效。
- 每个伯爵领只允许一个城堡矩形，最大128×128格，覆盖所有高度。城外自由建造，城堡内由领主授权。
- 近距离卫兵执法：每伯爵领登记上限5名，只有真实在附近并看见违规者的现任卫兵才可阻止施工作业。
- 后台抽象人口、粮食、木材、矿石和国库每5分钟推进一日；没有玩家在线时仍运行（服务端必须运行）。
- 5个内阁职位可由玩家或NPC担任。
- 拦截 PlayerTeleportEvent（包括常见传送命令、末影珍珠、传送门）；拦截常见传送物品。出生与死亡重生单独遵循原版生命周期，尚需实机测试。
- 状态保存在插件目录 realm.properties，以临时文件替换方式保存。

## 操作说明（原版客户端）
- 第9快捷栏的绑定地图不能掉落、放入容器或交换；死亡后自动恢复。按交换副手键（默认 F）呼出/收起；如果希望使用 M，打开 Minecraft 设置 → 控制 → 按键绑定，将「交换物品到副手」改为 M。潜行+交换键保留普通副手交换（未手持地图时）。
- 手持地图时滚轮调整四级缩放；右键选择地形、政治、经济、军事。政治图按需求由伯爵领→公国→王国分层（当前无帝国）；经济由模拟经济相对总量着色；军事仅显示现有登记卫兵，未模拟军队。白点为当前位置。原版服务端无法直接注册独立 M 键或全屏自定义界面。
- **地形更新必须使用新世界或新体验包目录**；已有区块不会重生成。不要删除原存档。
- 真实高程来源（公共领域）：NOAA NCEI ETOPO1 via [NOAA ERDDAP](https://upwell.pfeg.noaa.gov/erddap/griddap/etopo180.html)。构建日志和插件启动日志的 `NOAA relief: true/false` 指示是否实际包含该格网。地形坐标经过近似换算以保留原领地坐标。

## 技术基线

- Java 21
- Paper **1.21.4**（固定开发目标，非最新版本声明）
- Maven
- 仅用于全新测试服务器；不要在含有重要建筑数据的原有世界上试装。

## 构建

```bash
bash scripts/test-core.sh
mvn -B package
```

编译产物：`target/britannia1066-0.2.0.jar`。GitHub Actions 自动执行纯 Java 核心测试及 Maven 打包，并上传 JAR 作为流水线产物。实际启动与联机仍需验收。

## 一键本地体验包
在 [GitHub Actions](https://github.com/Cucumber418/Britannia-1066/actions) 的最新成功构建中下载 `Britannia1066-Local-Playtest-v0.2.0`，解压其中的体验包。安装 Java 21 后运行对应平台的启动脚本。首次从 Paper 官方下载固定的 1.21.4 服务端；阅读 EULA 并自行同意后启动。默认只绑定 127.0.0.1:25565，不对外开放。

本地构建体验包：`bash scripts/build-playtest.sh`（先 Maven 打包），生成到 `build/playtest/`。启动器源码为 `playtest/Launcher.java`。自动安装不会接受协议、安装 Java 或调整网络设置。此为测试原型，尚未实机联机验收。

## 全新测试服务器配置

1. 准备安装 Java 21 的 Paper 1.21.4 测试服；通过 Paper 官方分发渠道下载服务器 JAR。
2. 首次启动生成默认配置并正常关闭。**不要在已有世界上替换生成器。**
3. 构建插件，将 JAR 放进 `plugins/`。
4. 修改 `server.properties`：
   ```ini
   level-name=britannia
   allow-nether=false
   enable-command-block=false
   ```
5. 在 `bukkit.yml` 合并以下键（不要覆盖其他已有配置）：
   ```yaml
   settings:
     allow-end: false
   worlds:
     britannia:
       generator: Britannia1066
   ```
6. 启动新世界，用原版 1.21.4 客户端连接。默认初始出生位于原型伦敦附近；首次进入选择出生地，确认后唯一一次定位到该聚落；之后禁用传送。
7. 右键各伯爵领坐标处的宫廷代表，查看对话和任务；`/realm list` 显示坐标。如果测试服已有相同名字的世界，先备份并使用新的世界名、对应修改插件 config.yml。
8. 测试服配置应保持 online-mode=true；实际开放前须完成 docs/acceptance.md 的多人安全验收。

## 游戏指令

| 命令 | 功能 |
|---|---|
| /realm list | 所有伯爵领及宫廷坐标 |
| /realm where | 查看当前行政层级、持有人 |
| /realm origin c_london | 仅首次选择出身并定位 |
| /realm profile | 人物金币、声望、头衔 |
| /realm quest accept | 在当地宫廷代表10格内领任务 |
| /realm quest turnin | 交付16小麦，得40金币、25声望 |
| /realm petition c_london | 当地宫廷附近请求头衔；上级NPC需要功绩和好感 |
| /realm grant c_london 玩家名 | 由直接上级真人领主册封 |
| /realm castle pos1 / pos2 | 领主走到两个角并记录 |
| /realm castle create | 创建或替换唯一城堡区 |
| /realm castle allow 玩家名 | 授权城堡施工 |
| /realm castle deny 玩家名 | 撤销城堡授权 |
| /realm guard spawn | 部署铁傀儡原型卫兵 |
| /realm guard on / off | 启用/关闭就地执法 |
| /realm economy | 当前伯爵领的虚拟人口经济 |
| /realm cabinet d_kent | 查看内阁 |
| /realm appoint d_kent MILITARY 玩家名 | 任命内阁（可把玩家名替换为 NPC） |
| /realm npc c_london | 管理员部署测试宫廷代表 |

内阁职位枚举：DIPLOMACY（外交）、MILITARY（军事）、STEWARDSHIP（财政）、INTRIGUE（密探）、LEARNING（学识）。

## 下一阶段

详见 [验收与路线图](docs/acceptance.md)。

这是可迭代的开发原型，不是可直接公开运营的生产版服务器。历史边界、人物姓名与领主的所有初始数据仍需史料校订；现有行政树是游戏化抽象。当前实际领地和法理领地尚未分离；NPC尚无自由婚姻、继承或战争模拟。实体卫兵没有巡逻路线或正式逮捕系统，玩家建筑产权审计、更准确的历史地理与完整地形生态及反外挂也在后续阶段。
