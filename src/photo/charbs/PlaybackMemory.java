package photo.charbs;

import android.content.*;

/** Dedicated, bounded local history. SharedPreferences.apply queues disk I/O. */
final class PlaybackMemory {
    static final int SIZE=512;
    private final SharedPreferences prefs;
    private int cursor;

    PlaybackMemory(Context context, Rotation rotation,int interval) {
        prefs=context.getSharedPreferences("playback",Context.MODE_PRIVATE);
        cursor=prefs.getInt("next",0);
        for(int i=0;i<SIZE;i++) {
            String id=prefs.getString("slide"+((cursor+i)%SIZE),null);
            if(id!=null) rotation.remember(id);
        }
        // Version 0.2.0 stored progress as hundredths of a cycle.
        rotation.restorePhase(prefs.getInt("slideCount",prefs.getInt("phase",0)*interval/100));
    }

    void record(String id,int phase) {
        int slot=cursor;
        cursor=(cursor+1)%SIZE;
        prefs.edit().putString("slide"+slot,id).putInt("next",cursor).putInt("slideCount",phase).remove("phase").apply();
    }
}
