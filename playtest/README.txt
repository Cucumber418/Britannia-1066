BRITANNIA 1066 / 不列颠1066
v0.11.0 本地测试服（Windows、macOS、Linux）

快速开始
1. 先安装 Java 21（https://adoptium.net/temurin/releases/?version=21）。
   Minecraft 客户端须为正版 Java Edition 1.21.4。
2. 将本 ZIP 完整解压到一个全新的文件夹。本版存档格式改变，必须使用全新目录，无需继承旧存档。
   客户端必须安装 Fabric Loader（游戏版本 1.21.4，Loader 0.16.10 或兼容版本），
   Fabric API 1.21.4 及 britannia1066-client-0.11.0.jar。
   Fabric 安装器：https://fabricmc.net/use/installer/
   Fabric API：https://modrinth.com/mod/fabric-api/versions?g=1.21.4
   将客户端 JAR 和 Fabric API 放入 Minecraft 的 mods 文件夹，启动 Fabric 配置。
   若体验包有 client-mod 目录，其中是客户端模组；否则从 GitHub Actions 下载 Client 产物。
3. Windows 双击 start-windows.bat。
   macOS 双击 start-mac.command；也可在终端输入 bash + 空格，然后拖入该文件并回车。
   Linux 终端运行 bash start-linux.sh。
4. 首次启动自动从 Paper 官方下载固定 Minecraft 1.21.4 的稳定版服务端，
   校验 SHA-256；下载的版本锁定到本地，不自动升级。
   之后首次启动会展示 Minecraft EULA，阅读并自行决定是否输入 I AGREE。
   只有这样才会写入 eula=true，未同意不会启动服务器。
5. 看到控制台的 Done 后打开装好统一模组的 Fabric 1.21.4 -> 多人游戏 -> 直接连接：
      127.0.0.1:25565
6. 关闭服务器前，在服务端窗口输入 stop 并回车；不要直接强制结束进程。

默认仅监听本机 127.0.0.1，不会自动开放公网或修改防火墙。
这是本地体验版本，不是可以直接对外开放运营的服务器。

本版新世界：britannia_workforce。不要复制旧世界或旧插件数据。

体验指南
 - 按 O 打开统一领地总览（按键设置可重绑），也可输入 /realm panel；右键「不列颠纪年」打开统一面板，包括战略地图与在线玩家；进入聚落可打开村庄查看/编辑。
 - 聚落改为小农舍、小村、庄园及市镇；地基逐栋平整，村庄不再统一围墙。伦敦位于泰晤士河北岸。
 - 地图可拖动、滚轮缩放、切换地形/政治/经济/军事视图和行政层级。
 - 左上角有小地图；聊天显示主头衔。
 - 鸟瞰图点击空地即可规划建筑（含城墙），点击已有建筑升级。
 - 每人两张拓殖特许令，建村/接管共两次，首次免费，死亡不补回。右键特许令查看地点、材料及不足。
 - 村民一人一床；普通村民会死亡，大聚落卫兵会追击袭击者，禁止自然铁傀儡。
 - 村庄公告栏可查看居民名册。右键村民查看姓名、体力、适性与职责。
 - 村庄管理者可在现有建筑的空缺岗位指派职业、在平坦空地提交建造任务并选择风格；每村有0级小箱子；建成仓库优先使用。工匠走去领取材料并逐块施工；村民有36格持久背包，采集和加工完成后走去入库。
 - 新建村庄 /realm found <名称>，打开确认面板，消耗一张特许令（首次免费，此后需小屋材料及32小麦），立即拥有3人口。
 - 到NPC乡村 /realm claim 简化接管，首次免费；此后需要100金币、至少50声望；冒险者合计最多2村。
 - 新世界有分散村庄、城堡、湖泊及原版生物群系；旧世界不会自动更新地形。
 - 顶部左、中、右显示主头衔、金币、威望，第二行显示当前位置；初次加入从高清地图选择出身。
 - 总览的主头衔可切换实际拥有的头衔或冒险者身份；公爵及以上可选择一个下辖伯爵领作为直辖领地。
 - 旗帜设计器可选择旗面、颜色、徽记及位置，由领地所有者保存。
 - 快捷栏第9格绑定地图，正常滚轮切换物品；不再绑定 M/F。
 - 在纪年面板选择全屏战略地图，悬停领地显示资料。
 - 中央公告栏可查看人口、住房、粮食及评价；新建有床、门、屋顶及墙的房屋可增长人口。
 - 村庄税10%，伯爵新收入上缴20%，公爵新收入上缴15%；金库归头衔。
 - 红石及电路组件完全禁用，旧区块加载时清理红石矿与组件。
 - 右键宫廷NPC打开大面板。
 /realm help                     帮助
 /realm list                     查看46个伯爵领及宫廷坐标
 /realm where                    查看当前位置的封建层级
 /realm origin c_london          首次选择出身并定位到当地聚落
 /realm profile                  查看金币、声望、头衔和任务
 /realm primary [头衔ID]         更改主头衔
 /realm demesne                   公爵及以上选择直辖伯爵领
 /realm flag <领地ID>             设计旗帜
 /realm village                  查看村庄公告栏
 /realm treasury <头衔ID>        查看金库
 /realm withdraw <头衔ID> <金币>  领主支取金库金币
 /realm economy                  查看当地人口与经济
 /realm quest accept             在宫廷代表附近领取任务
 /realm quest turnin             交付16个小麦
 /realm petition c_london        获得足够声望和上级好感后申请册封
 /realm castle pos1 / pos2       领主设置城堡的两个角
 /realm castle create            领主划定城堡（最大128×128）
 /realm guard spawn              领主部署原型卫兵
 /realm guard on                 开启卫兵就地执法
 /realm cabinet c_london         查看内阁

必须安装本版统一客户端模组；登录后检查协议。管理界面均由统一模组显示，实体交易和仓库保留原版物品操作。
/helper 或 /realm help：领取分类帮助书；首次进入自动发放。
屏幕顶部：主头衔、金币、威望同一行；下方显示当前位置。聚落道路与房屋内有火把。

地图：docs/map-preview.png（基于 NOAA ETOPO1 高程的地形预览；行政区域为游戏化近似）
项目主页：https://github.com/Cucumber418/Britannia-1066

排障
- "Java not found" 或版本错误：安装 Java 21，重新打开终端。
- Paper 自动下载失败：打开官方 https://papermc.io/downloads/paper ，
  选择 Minecraft 1.21.4 的稳定版本，把下载的原始 Jar 改名为 paper.jar 放在本文件夹。
  启动器将提示手动文件未被校验，确认来自官方来源后启动。
- 正常启动后可以使用已经校验的本地 Paper JAR；Paper 首次初始化仍可能联网获取自己的依赖文件。
- 端口已占用：关掉其他监听 TCP 25565 的 Minecraft 服务端；不要改防火墙。
- 内存不足：默认最多 3GB Java 堆。可使用环境变量 BRITANNIA_RAM=2G 或 4G，
  具体取决于系统和客户端剩余内存。建议保留足够的系统内存。
- 日志报错：将 logs/latest.log 中相关报错发给开发者。
- 自定义地形只会在新世界生成；已有世界请先备份，不要覆盖重要存档。
- 首次进入请选择伯爵领，在其安全野外出生；选择后禁用传送。
- 默认铁傀儡卫兵是近距离执法原型，内阁职位、虚拟经济和NPC动态行为尚未达到正式版。
- 实际服务器联机尚需验收；本版不迁移旧世界。

许可提示：分发包仅内含本项目原创插件和启动器，不包含商业 Minecraft 客户端、
Java 安装器或 Paper 服务端二进制。Paper 由官方渠道按需下载。

职业改版：建造工、农民、卫兵、搬运工、伐木工、矿工；每级正式建筑一个岗位。右键居民查看体力、饱食、工作地点。卫兵营地切换政策；伐木营地领取魔棒选区。矿井提供镐和梯子，开掘3×3×16。/realm villagefriend <在线玩家> 切换友好。
