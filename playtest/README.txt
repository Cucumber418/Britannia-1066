BRITANNIA 1066 / 不列颠1066
v0.8.0 本地测试服（Windows、macOS、Linux）

快速开始
1. 先安装 Java 21（https://adoptium.net/temurin/releases/?version=21）。
   Minecraft 客户端须为正版 Java Edition 1.21.4。
2. 将本 ZIP 完整解压到一个全新的文件夹。新版可保留 v0.7.0 存档，升级方法见下。
   客户端必须安装 Fabric Loader（游戏版本 1.21.4，Loader 0.16.10 或兼容版本），
   Fabric API 1.21.4 及 britannia1066-client-0.8.0.jar。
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

从 v0.7.0 升级（不用重开世界）
 - 旧服输入 stop 正常关闭，完整备份旧体验包目录。
 - 将新版体验包解压到新目录；将旧目录的 britannia_organic 世界文件夹、
   plugins/Britannia1066 数据文件夹复制到新版对应位置。
 - 有自定义配置时核对迁移；旧客户端模组从 mods 移除，换成本版。
 - 或者在已备份的原目录替换 launcher.jar 与 plugins 内的插件 JAR，移除旧版 JAR。
 - 早于 v0.7.0 的地理存档不保证兼容。

体验指南
 - 按 O 打开统一领地总览（按键设置可重绑），也可输入 /realm panel；右键地图直接进入高清战略地图，点击总览可进入管理界面。
 - 聚落改为小农舍、小村、庄园及市镇；地基逐栋平整，村庄不再统一围墙。伦敦位于泰晤士河北岸。
 - 地图可拖动、滚轮缩放、切换地形/政治/经济/军事视图和行政层级。
 - 村庄公告栏可查看居民名册。右键村民查看姓名、体力、适性与职责。
 - 村庄管理者可指派职业、在平坦空地提交建造任务并选择风格；材料存入村庄仓库。
 - 新建村庄 /realm found <名称>，需要64橡木板、64圆石、32小麦、2白床，立即拥有4人口。
 - 到NPC乡村 /realm claim 简化接管，需要100金币、50声望；冒险者合计最多2村。
 - 新世界有分散村庄、城堡、湖泊及原版生物群系；旧世界不会自动更新地形。
 - 顶部左、中、右显示主头衔、金币、威望，第二行显示当前位置；初次加入从高清地图选择出身。
 - 总览的主头衔可切换实际拥有的头衔或冒险者身份；公爵及以上可选择一个下辖伯爵领作为直辖领地。
 - 旗帜设计器可选择旗面、颜色、徽记及位置，由领地所有者保存。
 - 快捷栏第9格绑定地图，正常滚轮切换物品；不再绑定 M/F。
 - 选中地图右键打开全屏战略地图，悬停领地显示资料。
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
- 首次进入请选择伯爵领出生；选择后禁用传送。
- 默认铁傀儡卫兵是近距离执法原型，内阁职位、虚拟经济和NPC动态行为尚未达到正式版。
- 实际服务器联机尚需验收；v0.7.0 世界可按上方步骤备份升级。

许可提示：分发包仅内含本项目原创插件和启动器，不包含商业 Minecraft 客户端、
Java 安装器或 Paper 服务端二进制。Paper 由官方渠道按需下载。
