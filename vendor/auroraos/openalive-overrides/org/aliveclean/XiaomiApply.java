package org.aliveclean;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.provider.Settings;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;

/** Direct system-level Xiaomi Super Wallpaper apply using SET_WALLPAPER_COMPONENT. */
public final class XiaomiApply {
    static void apply(Context c,XiaomiPacks.Pack p)throws Exception {
        ComponentName component=new ComponentName("org.aliveclean",
                "org.aliveclean.XiaomiWallpaper$"+Character.toUpperCase(p.id.charAt(0))+p.id.substring(1));
        WallpaperPicker.applyDirect(c,component);
    }
    public static void main(String[] args){
        try{
            if(args.length!=1||!Arrays.asList("moon","earth","mars","snowmountain","geometry","saturn").contains(args[0]))
                throw new IllegalArgumentException("Unsupported component");
            Looper.prepareMainLooper();
            Class<?> at=Class.forName("android.app.ActivityThread");
            Object thread=at.getMethod("systemMain").invoke(null);
            Context c=(Context)at.getMethod("getSystemContext").invoke(thread);
            String family=args[0];
            ComponentName component=new ComponentName("org.aliveclean",
                    "org.aliveclean.XiaomiWallpaper$"+Character.toUpperCase(family.charAt(0))+family.substring(1));
            WallpaperPicker.applyDirect(c,component);
            System.out.println("XIAOMI_APPLIED");
            System.exit(0);
        }catch(Throwable e){
            e.printStackTrace(System.out);
            System.exit(1);
        }
    }
}
