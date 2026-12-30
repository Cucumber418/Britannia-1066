package io.britannia1066.core;

/** Geographic ecology shared by the map renderer and actual world generator. */
public final class Ecology {
    public enum Zone { OCEAN, DEEP_OCEAN, COAST, RIVER, LAKE, PLAINS, MEADOW, FOREST, BIRCH_FOREST, DARK_FOREST, TAIGA, SWAMP, ROCKY, SNOW }
    private Ecology(){}
    public static Zone zone(Geography g,int x,int z,int h){
        if(g.landAt(x,z)==null)return h<45?Zone.DEEP_OCEAN:Zone.OCEAN;
        if(Terrain.settlement(g,x,z)!=null)return Zone.PLAINS;
        if(Terrain.lake(g,x,z)!=null)return Zone.LAKE;
        if(h<112&&Terrain.river(x,z))return Zone.RIVER;
        if(h<=66)return Zone.COAST;
        if(h>192)return Zone.SNOW;
        if(h>153)return Zone.ROCKY;
        double wet=Terrain.noise(x/220.0,z/220.0)*.65+Terrain.noise(x/70.0,z/70.0)*.35;
        double woods=Terrain.noise(x/155.0,z/155.0)*.78+Terrain.noise(x/52.0,z/52.0)*.22;
        if(h<83&&wet>.63)return Zone.SWAMP;
        if(h>125||ReliefGrid.latitude(z)>57.2){if(woods>-.28)return Zone.TAIGA;return Zone.MEADOW;}
        if(woods>.53)return Zone.DARK_FOREST;
        if(woods>.23)return wet<-.15?Zone.BIRCH_FOREST:Zone.FOREST;
        if(woods>-.09)return Zone.FOREST;
        return wet>-.2?Zone.PLAINS:Zone.MEADOW;
    }
    public static int trees(Zone zone){return switch(zone){case DARK_FOREST->14;case FOREST,BIRCH_FOREST->9;case TAIGA->10;case SWAMP->5;case PLAINS,MEADOW->1;default->0;};}
}
