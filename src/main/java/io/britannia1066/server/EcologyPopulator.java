package io.britannia1066.server;

import io.britannia1066.core.*;
import org.bukkit.*;
import org.bukkit.block.data.Bisected;
import org.bukkit.generator.*;
import java.util.*;

/** Use the real vanilla tree features in geographic forests; custom flowers and aquatic vegetation avoid redstone/features in towns. */
final class EcologyPopulator extends BlockPopulator {
    private final Geography g;
    EcologyPopulator(Geography g){this.g=g;}
    @Override public void populate(WorldInfo w,Random random,int chunkX,int chunkZ,LimitedRegion r){
        int baseX=chunkX*16,baseZ=chunkZ*16;
        int cx=baseX+8,cz=baseZ+8;Ecology.Zone zone=Ecology.zone(g,cx,cz,g.elevation(cx,cz));
        int attempts=Ecology.trees(zone);
        for(int i=0;i<attempts;i++){
            int x=baseX+random.nextInt(16),z=baseZ+random.nextInt(16),y=g.elevation(x,z)+1;
            Ecology.Zone here=Ecology.zone(g,x,z,y-1);
            if(Terrain.settlement(g,x,z)!=null||Ecology.trees(here)==0||!r.isInRegion(x,y,z)||r.getType(x,y,z)!=Material.AIR||!r.getType(x,y-1,z).isSolid())continue;
            // Prevent canopies from invading planned villages. Native features create natural branches, logs and leaf shapes.
            boolean near=false;for(int dx=-5;dx<=5&&!near;dx+=5)for(int dz=-5;dz<=5;dz+=5)if(Terrain.settlement(g,x+dx,z+dz)!=null){near=true;break;}if(near)continue;
            TreeType tree=switch(here){
                case TAIGA -> random.nextBoolean()?TreeType.REDWOOD:TreeType.TALL_REDWOOD;
                case BIRCH_FOREST -> random.nextBoolean()?TreeType.BIRCH:TreeType.TALL_BIRCH;
                case DARK_FOREST -> random.nextBoolean()?TreeType.DARK_OAK:TreeType.BIG_TREE;
                case SWAMP -> TreeType.SWAMP;
                default -> random.nextInt(5)==0?TreeType.BIG_TREE:random.nextInt(4)==0?TreeType.BIRCH:TreeType.TREE;
            };
            r.generateTree(new Location(null,x,y,z),random,tree);
        }
        Material[] flowers={Material.DANDELION,Material.POPPY,Material.CORNFLOWER,Material.OXEYE_DAISY,Material.AZURE_BLUET,Material.ALLIUM};
        for(int i=0;i<100;i++){
            int x=baseX+random.nextInt(16),z=baseZ+random.nextInt(16),h=g.elevation(x,z),y=h+1;
            if(Terrain.settlement(g,x,z)!=null||!r.isInRegion(x,y,z))continue;
            Ecology.Zone here=Ecology.zone(g,x,z,h);
            if((h<63||here==Ecology.Zone.LAKE)&&r.getType(x,y,z)==Material.WATER){
                if(random.nextInt(4)==0)r.setType(x,y,z,Material.SEAGRASS);
                else if(h<57&&random.nextInt(7)==0){int len=1+random.nextInt(Math.min(5,63-y+1));for(int dy=0;dy<len;dy++)if(r.getType(x,y+dy,z)==Material.WATER)r.setType(x,y+dy,z,dy==len-1?Material.KELP:Material.KELP_PLANT);}
                continue;
            }
            if(r.getType(x,y,z)!=Material.AIR)continue;
            Material ground=r.getType(x,h,z);
            if(here==Ecology.Zone.SNOW&&ground.isSolid()&&random.nextInt(4)==0){r.setType(x,y,z,Material.SNOW);continue;}
            if(ground!=Material.GRASS_BLOCK&&ground!=Material.PODZOL&&ground!=Material.COARSE_DIRT)continue;
            if(random.nextInt(6)==0){
                r.setType(x,y,z,here==Ecology.Zone.TAIGA||here==Ecology.Zone.DARK_FOREST?(random.nextBoolean()?Material.FERN:Material.BROWN_MUSHROOM):flowers[random.nextInt(flowers.length)]);
            }else if(random.nextInt(5)==0&&r.getType(x,y+1,z)==Material.AIR){
                Bisected lo=(Bisected)(here==Ecology.Zone.TAIGA?Material.LARGE_FERN:Material.TALL_GRASS).createBlockData(),hi=(Bisected)lo.clone();hi.setHalf(Bisected.Half.TOP);
                r.setBlockData(x,y,z,lo);r.setBlockData(x,y+1,z,hi);
            }else r.setType(x,y,z,here==Ecology.Zone.TAIGA?Material.FERN:Material.SHORT_GRASS);
        }
    }
}
