package com.warehouse.slotting.service;
import java.math.BigDecimal;
import java.util.*;
public final class HardConstraintEvaluator {
    private HardConstraintEvaluator() {}
    public static List<String> evaluate(boolean active, boolean storage, BigDecimal freeVolume, BigDecimal freeWeight,
            BigDecimal volume, BigDecimal weight, int l,int w,int h,int ml,int mw,int mh,boolean conflict) {
        List<String> reasons=new ArrayList<>();
        if(!active) reasons.add("LOCATION_INACTIVE");
        if(!storage) reasons.add("NOT_STORAGE_LOCATION");
        if(freeVolume.compareTo(volume)<0) reasons.add("INSUFFICIENT_VOLUME");
        if(freeWeight.compareTo(weight)<0) reasons.add("INSUFFICIENT_WEIGHT_CAPACITY");
        if(h>mh || !((l<=ml && w<=mw)||(w<=ml && l<=mw))) reasons.add("DIMENSIONS_EXCEEDED");
        if(conflict) reasons.add("INCOMPATIBLE_PRODUCTS");
        return List.copyOf(reasons);
    }
}
