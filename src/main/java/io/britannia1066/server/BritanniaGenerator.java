package io.britannia1066.server;

import io.britannia1066.core.Geography;
import org.bukkit.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.generator.WorldInfo;
import java.util.Random;

/** Lightweight original hand-drawn island terrain. Not a reproduction of an existing game map. */
public final class BritanniaGenerator extends ChunkGenerator {
    private final Geography map;
    public BritanniaGenerator(Geography map){this.map=map;}
    @Override public void generateNoise(WorldInfo world,Random random,int chunkX,int chunkZ,ChunkData data){
        int low=data.getMinHeight(),high=data.getMaxHeight(),sea=63;
        for(int x=0;x<16;x++)for(int z=0;z<16;z++){
            int wx=chunkX*16+x,wz=chunkZ*16+z,h=Math.min(high-2,map.elevation(wx,wz));
            data.setBlock(x,low,z,Material.BEDROCK);
            if(h-3>low+1)data.setRegion(x,low+1,z,x+1,h-3,z+1,Material.STONE);
            data.setRegion(x,h-3,z,x+1,h,z+1,h<sea?Material.SAND:Material.DIRT);
            data.setBlock(x,h,z,h<sea?Material.SAND:Material.GRASS_BLOCK);
            if(h<sea)data.setRegion(x,h+1,z,x+1,sea+1,z+1,Material.WATER);
            else if(Math.floorMod(wx*73856093L ^ wz*19349663L,19)==0 && h+1<high)data.setBlock(x,h+1,z,Material.SHORT_GRASS);
            // Dispersed prototype ore deposits, deterministic per generated chunk.
            for(int vein=0;vein<2;vein++){
                int y=low+4+random.nextInt(Math.max(1,h-low-9));
                if(y<h-4)data.setBlock(x,y,z,random.nextInt(8)==0?Material.IRON_ORE:Material.COAL_ORE);
            }
            if(h>sea && x>=2&&x<=13&&z>=2&&z<=13&& Math.floorMod(wx*4967L ^ wz*9973L,161)==0){
                for(int y=h+1;y<=h+4;y++)data.setBlock(x,y,z,Material.OAK_LOG);
                for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int dy=3;dy<=5;dy++){
                    if((dx!=0||dz!=0||dy>4)&&Math.abs(dx)+Math.abs(dz)<5)data.setBlock(x+dx,h+dy,z+dz,Material.OAK_LEAVES);
                }
            }
        }
    }
    @Override public Location getFixedSpawnLocation(World world,Random random){
        var seat=map.county("c_london");
        return new Location(world,seat.x()+3.5,map.elevation(seat.x()+3,seat.z())+1,seat.z()+0.5);
    }
}
