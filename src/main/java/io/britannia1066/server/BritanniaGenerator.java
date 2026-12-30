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
            for(var q:plan.blueprint(b))if(q.dx()==wx-b.x()&&q.dz()==wz-b.z())d.setBlock(x,b.floor()+q.dy(),z,ResidentService.blueprintData(q.block()));return;
        }
        var field=plan.fieldAt(wx,wz);
        if(field!=null){
            int cx=(field.x1()+field.x2())/2,cz=(field.z1()+field.z2())/2;
            for(var q:plan.blueprint(field))if(q.dx()==wx-cx&&q.dz()==wz-cz){
                d.setBlock(x,field.floor()+q.dy(),z,ResidentService.blueprintData(q.block()));
                if(q.block().equals("FARMLAND")){var crop=Material.valueOf(plan.fieldType(field).crop().plant).createBlockData();if(crop instanceof org.bukkit.block.data.Ageable age)age.setAge(age.getMaximumAge());d.setBlock(x,field.floor()+1,z,crop);}
            }return;
        }
        if(plan.path(wx,wz))d.setBlock(x,h,z,Material.DIRT_PATH);
        if(plan.light(wx,wz)){
            d.setBlock(x,h+1,z,Material.OAK_FENCE);d.setBlock(x,h+2,z,Material.TORCH);
        }
    }
    @Override public Location getFixedSpawnLocation(World world,Random random){
        var seat=map.county("c_london");return new Location(world,seat.x()+0.5,map.elevation(seat.x(),seat.z())+1,seat.z()+3.5);
    }
}
