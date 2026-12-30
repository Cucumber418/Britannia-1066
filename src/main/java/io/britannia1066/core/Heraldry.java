package io.britannia1066.core;

import java.util.Objects;

/** A small, validated, shared heraldic design. Index-only serialization is safe for networking and saves. */
public record Heraldry(int base,int second,int field,int charge,int ink,int position) {
    public static final int[] COLORS={0xff213e48,0xff244b80,0xff792d39,0xffaa383f,0xff285c45,0xff739052,0xff7e4c8a,0xffc09245,0xffe5c76b,0xffe9e3ce,0xffa9adb5,0xff232623,0xff82563e,0xffe18c49,0xff527d9c,0xffba7d94};
    public static final String[] COLOR_NAMES={"深海蓝","王室蓝","酒红","朱红","森林绿","橄榄绿","紫罗兰","赭金","明金","象牙白","银灰","墨黑","棕褐","橙金","雾蓝","淡玫瑰"};
    public static final String[] FIELDS={"纯色","左右分割","上下分割","四分","斜分","三条横带","偏左直带","十字分割"};
    public static final String[] CHARGES={"无","十字","菱形","环形","三角","剑","鸢尾花","太阳","阶梯塔","三圆徽"};
    public static final String[] POSITIONS={"居中","左侧","右侧","上方","下方"};
    public Heraldry{
        if(base<0||base>=COLORS.length||second<0||second>=COLORS.length||ink<0||ink>=COLORS.length||field<0||field>=FIELDS.length||charge<0||charge>=CHARGES.length||position<0||position>=POSITIONS.length)throw new IllegalArgumentException("Invalid heraldry");
    }
    public static Heraldry defaultFor(String id){
        int h=Objects.requireNonNull(id).hashCode(),base=Math.floorMod(h,7);return new Heraldry(base,(base+7+Math.floorMod(h>>>7,4))%COLORS.length,Math.floorMod(h>>>3,3),1+Math.floorMod(h>>>8,9),9,0);
    }
    public String encode(){return base+","+second+","+field+","+charge+","+ink+","+position;}
    public static Heraldry decode(String value){
        if(value==null||value.length()>32||!value.matches("[0-9]{1,2}(,[0-9]{1,2}){5}"))throw new IllegalArgumentException("Bad flag encoding");
        String[] s=value.split(",");return new Heraldry(Integer.parseInt(s[0]),Integer.parseInt(s[1]),Integer.parseInt(s[2]),Integer.parseInt(s[3]),Integer.parseInt(s[4]),Integer.parseInt(s[5]));
    }
    public Heraldry change(int index,int value){return switch(index){case 0->new Heraldry(value,second,field,charge,ink,position);case 1->new Heraldry(base,value,field,charge,ink,position);case 2->new Heraldry(base,second,value,charge,ink,position);case 3->new Heraldry(base,second,field,value,ink,position);case 4->new Heraldry(base,second,field,charge,value,position);case 5->new Heraldry(base,second,field,charge,ink,value);default->throw new IllegalArgumentException("Unknown field");};}
}
