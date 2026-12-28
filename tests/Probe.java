package photo.charbs;
import android.app.*;
import android.content.Intent;
import android.os.*;
import java.util.*;
import java.io.*;

public class Probe extends Instrumentation {
    String shown(Main main) {
        String[] id=new String[1];
        runOnMainSync(()->id[0]=main.current);
        return id[0];
    }
    String awaitPhoto(Main main,String previous) {
        for(int i=0;i<100;i++) {
            String id=shown(main);
            if(id!=null&&!id.equals(previous)) return id;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Slideshow did not advance");
    }
    void capture(Main main,String name) throws Exception {
        android.graphics.Bitmap shot=android.graphics.Bitmap.createBitmap(main.frame.getWidth(),
            main.frame.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        runOnMainSync(()->main.frame.draw(new android.graphics.Canvas(shot)));
        try(FileOutputStream out=getContext().openFileOutput(name+".png",0)) {
            shot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
        }
        shot.recycle();
    }
    public void onCreate(Bundle args) { start(); }
    public void onStart() {
        Bundle result=new Bundle();
        try {
            if(!Store.open(Store.seal("sample")).equals("sample")) throw new AssertionError();
            result.putString("keystore","OK");
            String root="127.0.0.1:1445/photos";
            try(Nas nas=new Nas("viewer","sample")) {
                Set<String> found=new TreeSet<>();
                List<String> children=nas.list(root);
                if(children.size()!=1) throw new AssertionError(children);
                if(nas.scan(Arrays.asList(root,children.get(0)),found)!=0||found.size()!=2)
                    throw new AssertionError(found);
                result.putString("browse_scan",found.toString());
                for(String id:found) {
                    Picture pic=new Picture(nas,id,getContext().getCacheDir());
                    if(pic.bitmap.getHeight()!=600||pic.bitmap.getWidth()!=400) throw new AssertionError(pic.details);
                }
                result.putString("decode_exif","OK");
                Store s=new Store(getContext());
                s.replace(found);
                if(!new Store(getContext()).hidden.equals(found)) throw new AssertionError();
                s.replace(Collections.emptySet());
                result.putString("exclusions","OK");
            }
            Store state=new Store(getContext());
            state.prefs.edit().putStringSet("roots",Collections.singleton(root))
                .putString("login",Store.seal("viewer")).putString("secret",Store.seal("sample"))
                .putInt("seconds",2).putInt("displayMode",Framing.BLUR).commit();
            Main main=(Main)startActivitySync(new Intent(getContext(),Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            String first=awaitPhoto(main,null);
            String second=awaitPhoto(main,first);
            runOnMainSync(()->main.frame.performClick());
            SystemClock.sleep(2500);
            if(!second.equals(shown(main))) throw new AssertionError("Pause failed");
            if(!Framing.crop(Framing.SMART,1560,1000,1280,800) ||
                Framing.crop(Framing.SMART,1520,1000,1280,800) ||
                Framing.crop(Framing.SMART,1000,1000,1280,800) ||
                Framing.crop(Framing.SMART,800,1200,1280,800) ||
                Framing.crop(Framing.SMART,1920,1080,1280,800)) throw new AssertionError("Crop threshold");
            if(main.backdrop==null || main.backdrop.getWidth()!=64) throw new AssertionError("Blur");
            long start=SystemClock.elapsedRealtime();
            for(int i=0;i<10;i++) Framing.backdrop(main.backdrop,1280,800);
            result.putLong("ten_blurs_ms",SystemClock.elapsedRealtime()-start);
            runOnMainSync(()->main.fitToggle.performClick());
            if(state.prefs.getInt("mode/"+second,-1)!=Framing.FILL ||
               main.front.getScaleType()!=android.widget.ImageView.ScaleType.CENTER_CROP)
                throw new AssertionError("Fill override");
            runOnMainSync(()->main.fitToggle.performClick());
            if(state.prefs.getInt("mode/"+second,-1)!=Framing.FIT) throw new AssertionError("Fit override");
            runOnMainSync(()->main.resetFit.performClick());
            if(state.prefs.contains("mode/"+second) ||
                !(main.front.getBackground() instanceof android.graphics.drawable.BitmapDrawable))
                throw new AssertionError("Reset");
            result.putString("framing","OK");
            runOnMainSync(()->main.star.performClick());
            if(!state.prefs.getStringSet("preferred",Collections.emptySet()).contains(second))
                throw new AssertionError("Preferred toggle failed");
            Rotation r=new Rotation();
            for(int every:new int[]{0,1,2,3,5,10,101}) {
                r.configure(Arrays.asList(first,second),Collections.singleton(second),every,true);
                int favorites=0;
                for(int i=0;i<100;i++) {
                    String id=r.choose(1,null);
                    if(id.equals(second)) favorites++;
                    r.shown(id);
                }
                if(favorites!=(every==0?0:100/every)) throw new AssertionError("Preferred interval");
                r.remove(second);
                if(!first.equals(r.choose(1,null))) throw new AssertionError("Hidden preferred");
            }
            Rotation restored=new Rotation();
            new PlaybackMemory(getContext(),restored,main.preferredInterval());
            if(!restored.allRecent(Arrays.asList(first,second))) throw new AssertionError("History");
            result.putString("preferred","OK");
            runOnMainSync(main::hide);
            if(!first.equals(awaitPhoto(main,second))||!new Store(getContext()).hidden.contains(second))
                throw new AssertionError("Hide failed");
            runOnMainSync(()->main.undo.performClick());
            if(!new Store(getContext()).hidden.isEmpty()) throw new AssertionError("Undo failed");
            SystemClock.sleep(1500);
            if(!shown(main).endsWith("blue.png")) {
                String prior=shown(main);
                // Only the restored, starred fixture can be blue at this point.
                runOnMainSync(()->{
                    main.rotation.configure(main.deck,main.preferred,1,true);
                    main.move(1);
                });
                awaitPhoto(main,prior);
            }
            SystemClock.sleep(900);
            if(!shown(main).endsWith("blue.png")) throw new AssertionError("Fixture selection");
            capture(main,"controls");
            runOnMainSync(()->main.pause(false));
            SystemClock.sleep(200);
            capture(main,"slideshow");
            runOnMainSync(main::finish);
            result.putString("play_pause_hide_undo","OK");
            finish(Activity.RESULT_OK,result);
        } catch(Throwable e) {
            result.putString("error",android.util.Log.getStackTraceString(e));
            finish(Activity.RESULT_CANCELED,result);
        }
    }
}
