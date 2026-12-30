package io.britannia1066.core;

import java.util.*;

/** 36 ordinary item slots, persisted independently of the loaded villager entity. */
public final class Backpack {
    public record Stack(int slot,String material,int amount){}
    private final Stack[] slots=new Stack[36];
    public List<Stack> contents(){return Arrays.stream(slots).filter(Objects::nonNull).toList();}
    public boolean empty(){return contents().isEmpty();}
    public int count(String material){return contents().stream().filter(s->s.material.equals(material)).mapToInt(Stack::amount).sum();}
    public int space(String material,int limit){int n=0;for(Stack s:slots)if(s==null)n+=limit;else if(s.material.equals(material))n+=Math.max(0,limit-s.amount);return n;}
    public int add(String material,int amount,int limit){
        int left=amount;for(int pass=0;pass<2;pass++)for(int i=0;i<slots.length&&left>0;i++){
            Stack s=slots[i];if(pass==0&&(s==null||!s.material.equals(material))||pass==1&&s!=null)continue;
            int old=s==null?0:s.amount,n=Math.min(left,Math.max(0,limit-old));if(n>0){slots[i]=new Stack(i,material,old+n);left-=n;}
        }return amount-left;
    }
    public int take(String material,int amount){int left=amount;for(int i=0;i<slots.length&&left>0;i++){Stack s=slots[i];if(s==null||!s.material.equals(material))continue;int n=Math.min(left,s.amount);slots[i]=n==s.amount?null:new Stack(i,material,s.amount-n);left-=n;}return amount-left;}
    public String encode(){return String.join(",",contents().stream().map(s->s.slot+":"+s.material+":"+s.amount).toList());}
    public static Backpack decode(String value){Backpack b=new Backpack();for(String part:value.split(",")){String[] a=part.split(":");if(a.length!=3)continue;int slot=Integer.parseInt(a[0]),n=Integer.parseInt(a[2]);if(slot>=0&&slot<36&&n>0&&n<=64&&a[1].matches("[A-Z0-9_]+"))b.slots[slot]=new Stack(slot,a[1],n);}return b;}
}
