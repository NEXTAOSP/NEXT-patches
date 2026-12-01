package org.aliveclean;

import android.app.Activity;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/** Direct system-level live wallpaper apply when SET_WALLPAPER_COMPONENT is granted, with picker fallback. */
final class WallpaperPicker {
    private static final String[] PACKAGES={
        "com.oplus.wallpapers","com.android.wallpaper.livepicker",
        "com.google.android.apps.wallpaper","com.android.wallpaper",
        "com.heytap.themestore","com.oplus.themestore","com.android.thememanager"
    };

    static void applyDirect(Context context,ComponentName wallpaper)throws Exception {
        WallpaperManager wm=WallpaperManager.getInstance(context);
        try{
            if(wm.getWallpaperId(WallpaperManager.FLAG_LOCK)>=0&&wm.getWallpaperInfo(WallpaperManager.FLAG_LOCK)==null){
                wm.clear(WallpaperManager.FLAG_LOCK);
            }
        }catch(Exception ignored){}
        Method m=WallpaperManager.class.getMethod("setWallpaperComponentWithFlags",ComponentName.class,int.class);
        m.invoke(wm,wallpaper,WallpaperManager.FLAG_SYSTEM|WallpaperManager.FLAG_LOCK);
        if(context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")==PackageManager.PERMISSION_GRANTED){
            Settings.Secure.putInt(context.getContentResolver(),"aurora_alive_wallpaper_style",0);
            Settings.Secure.putInt(context.getContentResolver(),"doze_always_on_wallpaper_enabled",1);
        }
    }

    static boolean open(Activity activity,ComponentName wallpaper,int request){
        if(activity.checkSelfPermission("android.permission.SET_WALLPAPER_COMPONENT")==PackageManager.PERMISSION_GRANTED){
            try{
                applyDirect(activity,wallpaper);
                new Handler(Looper.getMainLooper()).post(()->{
                    if(activity.isDestroyed()||activity.isFinishing())return;
                    try{
                        Method m=Activity.class.getDeclaredMethod("onActivityResult",int.class,int.class,Intent.class);
                        m.setAccessible(true);
                        m.invoke(activity,request,Activity.RESULT_OK,null);
                    }catch(Exception e){
                        android.util.Log.e("AliveClean","Direct apply callback failed",e);
                    }
                });
                return true;
            }catch(Exception e){
                android.util.Log.w("AliveClean","Direct SET_WALLPAPER_COMPONENT failed, falling back to picker",e);
            }
        }
        if(start(activity,new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,wallpaper),request))return true;
        Intent change=target(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER),wallpaper);
        Set<ComponentName> tried=new HashSet<>();
        for(ResolveInfo result:activity.getPackageManager().queryIntentActivities(change,PackageManager.MATCH_ALL)){
            ActivityInfo info=result.activityInfo;
            if(info==null||!info.exported||!info.enabled)continue;
            ComponentName entry=new ComponentName(info.packageName,info.name);
            if(tried.add(entry)&&start(activity,new Intent(change).setComponent(entry),request))return true;
        }
        ComponentName legacy=new ComponentName("com.android.wallpaper.livepicker",
                "com.android.wallpaper.livepicker.LiveWallpaperChange");
        if(tried.add(legacy)&&start(activity,new Intent(change).setComponent(legacy),request))return true;
        if(start(activity,target(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER),wallpaper),request)){
            manualSelection(activity);return false;
        }
        for(String name:PACKAGES){
            Intent launch=activity.getPackageManager().getLaunchIntentForPackage(name);
            if(launch!=null){
                launch.setFlags(0);
                if(start(activity,target(launch,wallpaper),request)){manualSelection(activity);return false;}
            }
        }
        if(start(activity,target(new Intent(Intent.ACTION_SET_WALLPAPER),wallpaper),request)){
            manualSelection(activity);return false;
        }
        throw new ActivityNotFoundException("未找到可用的系统壁纸应用，请启用系统壁纸或主题应用后重试");
    }

    private static Intent target(Intent intent,ComponentName wallpaper){
        return intent.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,wallpaper);
    }

    private static void manualSelection(Activity activity){
        Toast.makeText(activity,"系统未提供直接预览入口，请在动态壁纸中选择 OpenAlive 对应壁纸；若列表没有它，请启用系统动态壁纸选择器",Toast.LENGTH_LONG).show();
    }

    private static boolean start(Activity activity,Intent intent,int request){
        try{activity.startActivityForResult(intent,request);return true;}
        catch(ActivityNotFoundException|SecurityException e){
            android.util.Log.w("AliveClean","Wallpaper entry unavailable: "+intent,e);return false;
        }
    }

    static boolean applied(WallpaperManager manager,ComponentName expected,int result,
            boolean reliableResult,int previousHomeId,int previousLockId){
        boolean confirmed=reliableResult&&result==Activity.RESULT_OK;
        WallpaperInfo home=manager.getWallpaperInfo();
        if(home!=null&&expected.equals(home.getComponent())
                &&(confirmed||manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)!=previousHomeId))return true;
        if(Build.VERSION.SDK_INT>=34){
            WallpaperInfo lock=manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK);
            if(lock!=null&&expected.equals(lock.getComponent())
                    &&(confirmed||manager.getWallpaperId(WallpaperManager.FLAG_LOCK)!=previousLockId))return true;
        }
        return false;
    }
}
