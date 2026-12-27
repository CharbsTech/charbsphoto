package photo.charbs;

import android.app.*;
import android.content.*;
import android.os.SystemClock;
import android.util.Log;
import java.io.*;

public class Boot extends BroadcastReceiver {
    private static String bootId() {
        try(BufferedReader r=new BufferedReader(new FileReader("/proc/sys/kernel/random/boot_id"))) {
            return r.readLine();
        } catch(IOException|SecurityException ignored) { return ""; }
    }
    private static PendingIntent launch(Context c) {
        return PendingIntent.getActivity(c,0,
            new Intent(c,Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static void markSeen(Context c) {
        c.getSharedPreferences("frame",0).edit().putString("seenBoot",bootId()).apply();
        ((AlarmManager)c.getSystemService(Context.ALARM_SERVICE)).cancel(launch(c));
    }
    public void onReceive(Context c, Intent i) {
        SharedPreferences p=c.getSharedPreferences("frame",0);
        if(!p.getBoolean("boot",true)) return;
        String id=bootId();
        boolean known=id!=null&&!id.isEmpty();
        if(known && id.equals(p.getString("seenBoot",""))) return;
        long now=SystemClock.elapsedRealtime();
        long target=now+45000;
        if(Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
            // The 102KZ filters BOOT_COMPLETED but emits USER_PRESENT during startup.
            if(!known || now>300000) return;
            target=Math.max(now+5000,55000);
        } else if(!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        p.edit().putString("seenBoot",id).apply();
        ((AlarmManager)c.getSystemService(Context.ALARM_SERVICE)).setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,target,launch(c));
        Log.i("CharbsPhoto",i.getAction()+" at "+now+" ms, startup target "+target+" ms");
    }
}
