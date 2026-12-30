package io.britannia1066.server;

import io.britannia1066.core.*;
import org.bukkit.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import java.util.*;
import org.bukkit.generator.BiomeProvider;
import org.bukkit.generator.BlockPopulator;

/** Original 1066-inspired settlements, regional relief and continuous mineable caves. */
public final class BritanniaGenerator extends ChunkGenerator {
    private final Geography map;
    public BritanniaGenerator(Geography map){this.map=map;}
    @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo w){return new BritanniaBiomes(map);}
    @Override public boolean shouldGenerateMobs(){return true;}
    @Override public List<BlockPopulator> getDefaultPopulators(World w){return List.of(new EcologyPopulator(map));}
    @Override public int getBaseHeight(WorldInfo w,Random r,int x,int z,HeightMap hm){return Math.max(63,map.elevation(x,z))+1;}
    @Override public void generateNoise(WorldInfo world,Random random,int chunkX,int chunkZ,ChunkData data){
        int low=data.getMinHeight(),high=data.getMaxHeight(),sea=63;
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            int wx=chunkX*16+x,wz=chunkZ*16+z,h=Math.min(high-12,map.elevation(wx,wz));
            var town=Terrain.settlement(map,wx,wz);
            boolean land=map.landAt(wx,wz)!=null;
            data.setBlock(x,low,z,Material.BEDROCK);
            data.setRegion(x,low+1,z,x+1,Math.min(0,h-3),z+1,Material.DEEPSLATE);
            if(h-3>0)data.setRegion(x,0,z,x+1,h-3,z+1,Material.STONE);
            Ecology.Zone zone=Ecology.zone(map,wx,wz,h);
            Material top=switch(zone){
                case OCEAN,DEEP_OCEAN -> Math.floorMod(Terrain.hash(wx,2,wz),5)==0?Material.GRAVEL:Material.SAND;
                case COAST,LAKE -> Material.SAND;case ROCKY -> Material.STONE;case SNOW -> Material.SNOW_BLOCK;
                case TAIGA -> Math.floorMod(Terrain.hash(wx,1,wz),7)==0?Material.PODZOL:Material.GRASS_BLOCK;
                case SWAMP -> Math.floorMod(Terrain.hash(wx,2,wz),3)==0?Material.CLAY:Material.GRASS_BLOCK;default -> Material.GRASS_BLOCK;
            };if(town!=null&&land)top=Material.GRASS_BLOCK;
            data.setRegion(x,h-3,z,x+1,h,z+1,h<sea?Material.SAND:Material.DIRT);
            data.setBlock(x,h,z,top);
            Terrain.Lake lake=Terrain.lake(map,wx,wz);
            int water=lake==null?sea:lake.surface();
            if(h<water)data.setRegion(x,h+1,z,x+1,water+1,z+1,Material.WATER);
            for(int y=low+2;y<=h;y++){
                boolean cave=Terrain.cave(wx,y,wz,h,town!=null);
                boolean entrance=land&&lake==null&&Terrain.entrance(wx,y,wz,h,town!=null);
                if(cave||entrance){data.setBlock(x,y,z,land&&y>-50?Material.AIR:y<=-50?Material.LAVA:Material.WATER);continue;}
                if(y>=h-4)continue;
                Terrain.Ore ore=Terrain.ore(wx,y,wz);
                if(ore!=Terrain.Ore.NONE)data.setBlock(x,y,z,Material.valueOf((y<0?"DEEPSLATE_":"")+ore.name()+"_ORE"));
            }
            if(lake!=null)continue;
            if(land&&h>=sea&&h<112&&town==null&&Terrain.river(wx,wz)){data.setBlock(x,h-2,z,Material.GRAVEL);data.setBlock(x,h-1,z,Material.WATER);data.setBlock(x,h,z,Material.WATER);continue;}
            if(land&&h>=sea&&town!=null){settlement(data,x,z,h,wx-town.x(),wz-town.z(),town.id(),town.primary());continue;}

        }
    }
    private void settlement(ChunkData d,int x,int z,int h,int dx,int dz,String id,boolean primary){
        int ax=Math.abs(dx),az=Math.abs(dz);
        boolean fort=primary&&java.util.Set.of("c_london","c_york","c_wessex","c_kent","c_chester","c_dublin","c_edinburgh","c_gloucester").contains(id);
        if(fort&&Math.max(ax,az)==25&&Math.min(ax,az)>2){
            d.setBlock(x,h,z,Material.COBBLESTONE);
            for(int y=1;y<=4;y++)d.setBlock(x,h+y,z,Material.OAK_LOG);
            d.setBlock(x,h+5,z,Material.OAK_FENCE);return;
        }
        Material station=null;
        if(dx==5&&dz==15)station=Material.COMPOSTER;
        if(dx==-7&&dz==6)station=Material.SMITHING_TABLE;
        if(dx==-7&&dz==9)station=Material.BLAST_FURNACE;
        if(dx==6&&dz==5)station=Material.BARREL;
        if(dx==-7&&dz==15)station=Material.STONECUTTER;
        if(dx==-7&&dz==-5)station=Material.FLETCHING_TABLE;
        if(dx==6&&dz==-5)station=Material.CRAFTING_TABLE;
        if(station!=null){d.setBlock(x,h,z,Material.COBBLESTONE);d.setBlock(x,h+1,z,station);return;}
        if(ax<=2&&az<=25||az<=2&&ax<=25){
            d.setBlock(x,h,z,Material.DIRT_PATH);
            if(streetLight(dx,dz)){d.setBlock(x,h+1,z,Material.OAK_FENCE);d.setBlock(x,h+2,z,Material.TORCH);}
            return;
        }
        // County castellum: an early timber-and-stone enclosure with a separate lord's hall.
        if(primary&&dx>=-24&&dx<=-8&&dz>=-26&&dz<=-7){
            int a=Math.abs(dx+16),b=Math.abs(dz+17);
            if((a==8||b==9)&&!(dx==-16&&dz==-8)){
                d.setBlock(x,h,z,Material.COBBLESTONE);
                for(int y=1;y<=4;y++)d.setBlock(x,h+y,z,y<=2?Material.COBBLESTONE:Material.OAK_LOG);
                d.setBlock(x,h+5,z,Material.OAK_FENCE);return;
            }
            if(house(d,x,z,h,dx+16,dz+19,4,3,true))return;
            d.setBlock(x,h,z,Material.COBBLESTONE);return;
        }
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
    static boolean streetLight(int dx,int dz){int ax=Math.abs(dx),az=Math.abs(dz);return (ax==2&&(az==7||az==14||az==21))||(az==2&&(ax==7||ax==14||ax==21));}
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
        if(dx==0&&dz==-1)d.setBlock(x,h+1,z,Material.TORCH);
        int roof=4+Math.max(0,rz-az)/2;
        d.setBlock(x,h+roof,z,Material.HAY_BLOCK);
        if(ax==rx&&az<=rz&&roof>4)for(int y=4;y<roof;y++)d.setBlock(x,h+y,z,Material.OAK_PLANKS);
        return true;
    }
    @Override public Location getFixedSpawnLocation(World world,Random random){
        var seat=map.county("c_london");return new Location(world,seat.x()+0.5,map.elevation(seat.x(),seat.z())+1,seat.z()+3.5);
    }
}
