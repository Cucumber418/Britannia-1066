package io.britannia1066.server;

import io.britannia1066.core.*;
import org.bukkit.block.Biome;
import org.bukkit.generator.*;
import java.util.*;

/** Vanilla ecological biomes, aligned with the geographical terrain rather than random world seed biomes. */
final class BritanniaBiomes extends BiomeProvider {
    private final Geography g;
    private final ThreadLocal<LinkedHashMap<Long,Biome>> cache=ThreadLocal.withInitial(()->new LinkedHashMap<>(256,.75f,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Long,Biome> e){return size()>256;}
    });
    BritanniaBiomes(Geography g){this.g=g;}
    static Biome biome(Ecology.Zone z){return switch(z){
        case OCEAN->Biome.OCEAN;case DEEP_OCEAN->Biome.DEEP_OCEAN;case COAST->Biome.BEACH;case RIVER,LAKE->Biome.RIVER;
        case PLAINS->Biome.PLAINS;case MEADOW->Biome.MEADOW;case FOREST->Biome.FOREST;case BIRCH_FOREST->Biome.BIRCH_FOREST;
        case DARK_FOREST->Biome.DARK_FOREST;case TAIGA->Biome.TAIGA;case SWAMP->Biome.SWAMP;case ROCKY->Biome.STONY_PEAKS;case SNOW->Biome.SNOWY_SLOPES;
    };}
    @Override public Biome getBiome(WorldInfo w,int x,int y,int z){
        long key=((long)x<<32)^(z&0xffffffffL);
        return cache.get().computeIfAbsent(key,k->biome(Ecology.zone(g,x,z,g.elevation(x,z))));
    }
    @Override public List<Biome> getBiomes(WorldInfo w){return Arrays.stream(Ecology.Zone.values()).map(BritanniaBiomes::biome).distinct().toList();}
}
