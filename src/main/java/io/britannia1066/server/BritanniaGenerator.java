package io.britannia1066.server;

import io.britannia1066.core.*;
import org.bukkit.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import java.util.Random;

/** Original 1066-inspired settlements, regional relief and continuous mineable caves. */
public final class BritanniaGenerator extends ChunkGenerator {
    private final Geography map;
    public BritanniaGenerator(Geography map){this.map=map;}
    @Override public void generateNoise(WorldInfo world,Random random,int chunkX,int chunkZ,ChunkData data){
        int low=data.getMinHeight(),high=data.getMaxHeight(),sea=63;
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            int wx=chunkX*16+x,wz=chunkZ*16+z,h=Math.min(high-12,map.elevation(wx,wz));
            var town=Terrain.settlement(map,wx,wz);
            boolean land=map.landAt(wx,wz)!=null;
            data.setBlock(x,low,z,Material.BEDROCK);
            data.setRegion(x,low+1,z,x+1,Math.min(0,h-3),z+1,Material.DEEPSLATE);
            if(h-3>0)data.setRegion(x,0,z,x+1,h-3,z+1,Material.STONE);
            Material top=h<sea?Material.SAND:h>188?Material.STONE:h>161?Material.COARSE_DIRT:Material.GRASS_BLOCK;
            if(h>222)top=Material.SNOW_BLOCK;
            data.setRegion(x,h-3,z,x+1,h,z+1,h<sea?Material.SAND:Material.DIRT);
            data.setBlock(x,h,z,top);
            if(h<sea)data.setRegion(x,h+1,z,x+1,sea+1,z+1,Material.WATER);
            for(int y=low+2;y<=h;y++){
                boolean cave=Terrain.cave(wx,y,wz,h,town!=null);
                boolean entrance=land&&Terrain.entrance(wx,y,wz,h,town!=null);
                if(cave||entrance){data.setBlock(x,y,z,land&&y>-50?Material.AIR:y<=-50?Material.LAVA:Material.WATER);continue;}
                if(y>=h-4)continue;
                Terrain.Ore ore=Terrain.ore(wx,y,wz);
                if(ore!=Terrain.Ore.NONE)data.setBlock(x,y,z,Material.valueOf((y<0?"DEEPSLATE_":"")+ore.name()+"_ORE"));
            }
            if(land&&h>=sea&&h<112&&town==null&&Terrain.river(wx,wz)){data.setBlock(x,h-2,z,Material.GRAVEL);data.setBlock(x,h-1,z,Material.WATER);data.setBlock(x,h,z,Material.WATER);continue;}
            if(land&&h>=sea&&town!=null){settlement(data,x,z,h,wx-town.x(),wz-town.z(),town.id());continue;}
            if(land&&h>=sea&&h<160&&!Terrain.entrance(wx,h,wz,h,false)){
                double woods=Terrain.noise(wx/130.0,wz/130.0);
                if(Math.floorMod(Terrain.hash(wx,4,wz),13)==0)data.setBlock(x,h+1,z,Material.SHORT_GRASS);
                if(woods>-.2&&Math.floorMod(Terrain.hash(wx,6,wz),woods>.45?39:131)==0&&x>=2&&x<=13&&z>=2&&z<=13){
                    Material log=h>120?Material.SPRUCE_LOG:Material.OAK_LOG,leaves=h>120?Material.SPRUCE_LEAVES:Material.OAK_LEAVES;
                    for(int y=h+1;y<=h+4;y++)data.setBlock(x,y,z,log);
                    for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int dy=3;dy<=5;dy++)
                        if((dx!=0||dz!=0||dy>4)&&Math.abs(dx)+Math.abs(dz)<5)data.setBlock(x+dx,h+dy,z+dz,leaves);
                }
            }
        }
    }
    private void settlement(ChunkData d,int x,int z,int h,int dx,int dz,String id){
        int ax=Math.abs(dx),az=Math.abs(dz);
        boolean fort=java.util.Set.of("c_london","c_york","c_wessex","c_kent","c_chester","c_dublin","c_edinburgh","c_gloucester").contains(id);
        if(fort&&Math.max(ax,az)==25&&Math.min(ax,az)>2){
            d.setBlock(x,h,z,Material.COBBLESTONE);
            for(int y=1;y<=4;y++)d.setBlock(x,h+y,z,Material.OAK_LOG);
            d.setBlock(x,h+5,z,Material.OAK_FENCE);return;
        }
        if(ax<=2&&az<=25||az<=2&&ax<=25){d.setBlock(x,h,z,Material.DIRT_PATH);return;}
        // Common hall, timber-and-thatch cottages, and fields; no post-Conquest stone keep assumed.
        if(house(d,x,z,h,dx+11,dz+13,6,4,true))return;
        for(int cx:new int[]{-17,10,20})for(int cz:new int[]{10,-12}){
            if(cx==-17&&cz==-12)continue;
            if(house(d,x,z,h,dx-cx,dz-cz,3,4,false))return;
        }
        if(dx>=5&&dx<=21&&dz>=17&&dz<=23){
            d.setBlock(x,h,z,dz==20?Material.WATER:Material.FARMLAND);
            if(dz!=20){var crop=Material.WHEAT.createBlockData();if(crop instanceof org.bukkit.block.data.Ageable a)a.setAge(a.getMaximumAge());d.setBlock(x,h+1,z,crop);}
        }
    }
    private boolean house(ChunkData d,int x,int z,int h,int dx,int dz,int rx,int rz,boolean hall){
        int ax=Math.abs(dx),az=Math.abs(dz);if(ax>rx+1||az>rz+1)return false;
        if(ax<=rx&&az<=rz){
            d.setBlock(x,h,z,Material.COBBLESTONE);
            boolean wall=ax==rx||az==rz;
            if(!wall)d.setBlock(x,h,z,Material.OAK_PLANKS);
            else for(int i=1;i<=3;i++){
                if(dx==0&&dz==rz&&i<=2){
                    org.bukkit.block.data.type.Door door=(org.bukkit.block.data.type.Door)Material.OAK_DOOR.createBlockData();
                    door.setFacing(org.bukkit.block.BlockFace.SOUTH);
                    door.setHalf(i==1?org.bukkit.block.data.Bisected.Half.BOTTOM:org.bukkit.block.data.Bisected.Half.TOP);
                    d.setBlock(x,h+i,z,door);continue;
                }
                if(i==2&&((ax==rx&&dz==0)||(az==rz&&ax==2)))continue;
                d.setBlock(x,h+i,z,ax==rx&&az==rz||i==1?Material.OAK_LOG:Material.OAK_PLANKS);
            }
        }
        if(!hall&&ax==1&&(dz==0||dz==1)){
            org.bukkit.block.data.type.Bed bed=(org.bukkit.block.data.type.Bed)Material.WHITE_BED.createBlockData();
            bed.setFacing(org.bukkit.block.BlockFace.SOUTH);bed.setPart(dz==0?org.bukkit.block.data.type.Bed.Part.FOOT:org.bukkit.block.data.type.Bed.Part.HEAD);
            d.setBlock(x,h+1,z,bed);
        }
        int roof=4+Math.max(0,rz-az)/2;
        d.setBlock(x,h+roof,z,Material.HAY_BLOCK);
        if(ax==rx&&az<=rz&&roof>4)for(int y=4;y<roof;y++)d.setBlock(x,h+y,z,Material.OAK_PLANKS);
        return true;
    }
    @Override public Location getFixedSpawnLocation(World world,Random random){
        var seat=map.county("c_london");return new Location(world,seat.x()+0.5,map.elevation(seat.x(),seat.z())+1,seat.z()+3.5);
    }
}
