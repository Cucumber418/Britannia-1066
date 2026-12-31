package io.britannia1066.core;

import java.util.List;

/** All plugin commands, grouped into book-sized pages; no operator-only vanilla command catalog. */
public final class HelpPages {
    private HelpPages(){}
    public static final List<String> PAGES=List.of(
        "§6§l不列颠纪年\n§8冒险者手册\n§0\n2  入门与地图\n3  角色与任务\n4  村庄总览\n5  建村与接管\n6  财政\n7  头衔与册封\n8  内阁\n9–10  城堡与卫兵\n11  管理与规则",
        "§6入门与地图§0\n/realm help\n打开本手册。\n/realm panel 领地总览\n/helper\n领取或更新手册。\n/realm where\n查看当前位置与领主。\n/realm map\n打开战略地图。\n/realm atlas / satellite\n打开实时卫星地图网页。\n/realm list\n查看全部伯爵领ID。",
        "§6角色与任务§0\n/realm origin [ID]\n仅新角色选择出生地。\n/realm profile\n查看金币威望和头衔。\n/realm primary [ID]\n选择实际持有的主头衔。\n/realm quest accept\n宫廷附近领取委托。\n/realm quest turnin\n携带16个小麦，回宫廷交付。\n右键NPC可打开对话。",
        "§6村庄总览§0\n/realm villages\n列出当地村庄及坐标。\n/realm village [村ID]\n打开村庄面板。\n右键公告栏：人口、住房、粮食、名册。\n管理者可指派建筑空缺岗位、提交施工订单。饱食靠吃饭、体力靠床铺。卫兵营地切换政策；伐木营地领取魔棒。/realm villagefriend <玩家> 切换友好。",
        "§6建村与接管§0\n/realm found <村名>\n新建与接管均消耗一张拓殖特许令。\n初始两张，首次使用免费；死亡不补充。右键令牌查看材料与条件。\n需离其他村庄至少150格。\n/realm claim\n在NPC乡村接管；首次免费，此后100金币，至少50声望。\n冒险者最多持有2村。",
        "§6财政§0\n/realm economy\n查看当地经济。\n/realm treasury [ID]\n查看头衔金库。\n/realm withdraw\n<ID> <金币数>\n领主从自己的头衔金库提取金币。\n/realm deposit <ID> <金币数>\n存入自己的金库。私属村庄税后余款自动入私人钱包。村税逐级缴纳。",
        "§6头衔与册封§0\n/realm form <ID>\n超过60%法理伯爵领且600威望可建立未成立公国。\n/realm petition <ID>\n在当前宫廷附近申请当地头衔；需声望。\n/realm grant\n<ID> <在线玩家>\n上级领主授予直属头衔。\n/realm demesne\n公爵及以上选择一个直辖伯爵领。\n/realm flag <ID>\n领地所有者设计旗帜。",
        "§6内阁§0\n/realm cabinet <ID>\n查看内阁成员。\n/realm appoint\n<ID> <职位> <玩家/NPC>\n职位代码：\nDIPLOMACY 外交\nMILITARY 军事\nSTEWARDSHIP 财政\nINTRIGUE 密谋\nLEARNING 学识",
        "§6城堡管理§0\n/realm castle pos1\n站在第一角设置边界。\n/realm castle pos2\n设置第二角。\n/realm castle create\n根据两点建立保护区。\n仅本地伯爵；最大128×128。\n城堡外默认自由建造。",
        "§6城堡与卫兵§0\n/realm castle allow\n<在线玩家> 授予建造权。\n/realm castle deny\n<在线玩家> 撤回建造权。\n/realm guard spawn\n部署卫兵（最多5）。\n/realm guard on\n开启卫兵执法。\n/realm guard off\n关闭卫兵执法。",
        "§6管理与规则§0\n/realm npc <头衔ID>\n仅管理员：部署宫廷NPC。\n/brit 与 /realm 等价。\n< > 必填；[ ] 可选。\n禁止传送、禁止红石。\n地图绑定第9快捷格。\n手册遗失可 /helper\n原版Minecraft指令不属于本手册。"
    );
}
