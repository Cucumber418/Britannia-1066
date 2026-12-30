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
            if(h-3>low+1)data.setRegion(x,low+1,z,x+1,Math.min(0,h-3),z+1,Material.DEEPSLATE);
            if(h-3>0)data.setRegion(x,0,z,x+1,h-3,z+1,Material.STONE);
            Ecology.Zone zone=Ecology.zone(map,wx,wz,h);
            Material top=switch(zone){
                case OCEAN,DEEP_OCEAN -> Math.floorMod(Terrain.hash(wx,2,wz),5)==0?Material.GRAVEL:Material.SAND;
                case COAST -> Math.floorMod(Terrain.hash(wx,1,wz),7)==0?Material.GRAVEL:Material.SAND;case LAKE -> Material.GRAVEL;case ROCKY -> Terrain.noise(wx/18.0,wz/18.0)>.18?Material.STONE:Material.GRASS_BLOCK;case SNOW -> Material.SNOW_BLOCK;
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
                boolean entrance=false;
                if(cave||entrance){data.setBlock(x,y,z,y<=-50?Material.LAVA:land&&h>66&&lake==null?Material.AIR:Material.WATER);continue;}
                if(y>=h-4)continue;
                Terrain.Ore ore=Terrain.ore(wx,y,wz);
                if(ore!=Terrain.Ore.NONE)data.setBlock(x,y,z,Material.valueOf((y<0?"DEEPSLATE_":"")+ore.name()+"_ORE"));
            }
            if(lake!=null)continue;
            if(land&&h>=sea&&h<112&&Terrain.river(wx,wz)){data.setBlock(x,h-2,z,Material.GRAVEL);data.setBlock(x,h-1,z,Material.WATER);data.setBlock(x,h,z,Material.WATER);continue;}
            if(land&&h>=sea&&town!=null){settlement(data,x,z,h,wx,wz,map.layout(town.id()));continue;}

        }
    }
    private void settlement(ChunkData d,int x,int z,int h,int wx,int wz,SettlementLayout plan){
        var b=plan.buildingAt(wx,wz);
        if(b!=null){
            int dx=wx-b.x(),dz=wz-b.z();
            int u=switch(b.rotation()){case 0->dx;case 1->dz;case 2->-dx;default->-dz;};
            int v=switch(b.rotation()){case 0->dz;case 1->-dx;case 2->-dz;default->dx;};
            house(d,x,z,h,u,v,b);return;
        }
        var field=plan.fieldAt(wx,wz);
        if(field!=null){
            d.setBlock(x,h,z,wz==field.irrigation()?Material.WATER:Material.FARMLAND);
            if(wz!=field.irrigation()){
                Material cropType=plan.prosperity()<52&&Math.floorMod(field.x1(),3)==0?Material.CARROTS:Material.WHEAT;
                var crop=cropType.createBlockData();if(crop instanceof org.bukkit.block.data.Ageable a)a.setAge(a.getMaximumAge());d.setBlock(x,h+1,z,crop);
            }return;
        }
        if(plan.path(wx,wz))d.setBlock(x,h,z,Material.DIRT_PATH);
        if(plan.light(wx,wz)){
            d.setBlock(x,h+1,z,Material.OAK_FENCE);d.setBlock(x,h+2,z,Material.TORCH);
        }
    }
    private void house(ChunkData d,int x,int z,int h,int dx,int dz,SettlementLayout.Building b){
        int rx=b.rx(),rz=b.rz(),ax=Math.abs(dx),az=Math.abs(dz);if(ax>rx+1||az>rz+1)return;
        org.bukkit.block.BlockFace facing=switch(b.rotation()){case 0->org.bukkit.block.BlockFace.SOUTH;case 1->org.bukkit.block.BlockFace.WEST;case 2->org.bukkit.block.BlockFace.NORTH;default->org.bukkit.block.BlockFace.EAST;};
        if(ax<=rx&&az<=rz){
            boolean wall=ax==rx||az==rz;d.setBlock(x,h,z,wall?Material.COBBLESTONE:Material.OAK_PLANKS);
            if(wall)for(int i=1;i<=3;i++){
                if(dx==0&&dz==rz&&i<=2){
                    org.bukkit.block.data.type.Door door=(org.bukkit.block.data.type.Door)Material.OAK_DOOR.createBlockData();
                    door.setFacing(facing);door.setHalf(i==1?org.bukkit.block.data.Bisected.Half.BOTTOM:org.bukkit.block.data.Bisected.Half.TOP);d.setBlock(x,h+i,z,door);continue;
                }
                if(i==2&&((ax==rx&&dz==0)||(az==rz&&ax==2)))continue;
                Material m=ax==rx&&az==rz?Material.OAK_LOG:b.stone()||b.hall()&&i==1?Material.COBBLESTONE:i==1?Material.OAK_LOG:Material.OAK_PLANKS;
                d.setBlock(x,h+i,z,m);
            }
        }
        int bedIndex=dx==-1&&(dz==0||dz==1)?0:dx==1&&(dz==0||dz==1)?1:dx==-1&&(dz==-2||dz==-1)?2:dx==1&&(dz==-2||dz==-1)?3:-1;
        if(!b.hall()&&bedIndex>=0&&bedIndex<b.beds()){
            org.bukkit.block.data.type.Bed bed=(org.bukkit.block.data.type.Bed)Material.WHITE_BED.createBlockData();
            bed.setFacing(facing);bed.setPart(dz==0||dz==-2?org.bukkit.block.data.type.Bed.Part.FOOT:org.bukkit.block.data.type.Bed.Part.HEAD);d.setBlock(x,h+1,z,bed);
        }
        if(dx==0&&dz==-1)d.setBlock(x,h+1,z,Material.TORCH);
        if(b.hall()&&dx==0&&dz==-2)d.setBlock(x,h+1,z,Material.CRAFTING_TABLE);
        int roof=4+Math.max(0,rz-az)/2;
        Material roofing=b.stone()&&b.hall()?Material.SPRUCE_PLANKS:Material.HAY_BLOCK;
        d.setBlock(x,h+roof,z,roofing);
        if(ax==rx&&az<=rz&&roof>4)for(int y=4;y<roof;y++)d.setBlock(x,h+y,z,Material.OAK_PLANKS);
    }
    @Override public Location getFixedSpawnLocation(World world,Random random){
        var seat=map.county("c_london");return new Location(world,seat.x()+0.5,map.elevation(seat.x(),seat.z())+1,seat.z()+3.5);
    }
}
