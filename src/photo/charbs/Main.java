package photo.charbs;
import android.app.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.text.InputType;
import android.content.*;
import android.graphics.Color;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Main extends Activity {
    final Handler ui=new Handler();
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final ExecutorService scanner=Executors.newSingleThreadExecutor();
    Future<?> scanning;
    final List<String> deck=new ArrayList<>();
    Store store;
    SharedPreferences prefs;
    FrameLayout frame;
    ImageView front,back;
    LinearLayout framingBar;
    Button fitToggle,resetFit;
    android.graphics.Bitmap backdrop;
    int imageW,imageH;
    TextView status;
    TextClock clock;
    LinearLayout controls;
    Button undo,star;
    final Rotation rotation=new Rotation();
    PlaybackMemory memory;
    final Set<String> unreadable=new HashSet<>();
    int preferredInterval() {
        return prefs.getInt("every",Rotation.fromPercent(prefs.getInt("preferredPercent",10)));
    }
    Set<String> preferred;
    String current,lastHidden,details;
    int generation;
    boolean active,paused,busy,night;
    long refresh;
    Nas nas; // worker only
    Future<?> work;
    final Runnable tick=()->move(1);
    final Runnable retry=()->scan();
    volatile long lastProgress;
    final Runnable scanWatch=new Runnable() {
        public void run() {
            long remaining=45000-(SystemClock.elapsedRealtime()-lastProgress);
            if(remaining>0) { ui.postDelayed(this,remaining); return; }
            if(scanning==null || scanning.isDone()) return;
            scanning.cancel(true);
            android.util.Log.w("CharbsPhoto","No scan progress for 45 seconds");
            if(deck.isEmpty()) {
                notice("NAS took too long to respond • Retrying in 20 s");
                ui.postDelayed(retry,20000);
            } else refresh=SystemClock.elapsedRealtime()+60000;
        }
    };

    public void onCreate(Bundle state) {
        super.onCreate(state);
        store=new Store(this);
        prefs=store.prefs;
        memory=new PlaybackMemory(this,rotation,preferredInterval());
        preferred=new HashSet<>(prefs.getStringSet("preferred",Collections.emptySet()));
        Boot.markSeen(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        frame=new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        front=new ImageView(this);
        back=new ImageView(this);
        // Continue the system launch artwork until the first slide fades over it.
        android.util.TypedValue background=new android.util.TypedValue();
        if(getTheme().resolveAttribute(android.R.attr.windowBackground,background,true)
                && background.resourceId!=0) {
            front.setImageResource(background.resourceId);
            front.setScaleType(ImageView.ScaleType.FIT_CENTER);
        }
        getWindow().setBackgroundDrawable(null);
        frame.addView(back);
        frame.addView(front);
        status=label("CharbsPhoto",22);
        status.setBackgroundColor(0xaa111617);
        FrameLayout.LayoutParams caption=new FrameLayout.LayoutParams(-2,-2,
            Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        caption.bottomMargin=90;
        frame.addView(status,caption);
        clock=new TextClock(this);
        clock.setTextSize(26);
        clock.setTextColor(Color.WHITE);
        clock.setShadowLayer(6,1,2,Color.BLACK);
        clock.setPadding(28,20,28,20);
        clock.setFormat12Hour("EEE, MMM d   h:mm a");
        clock.setFormat24Hour("EEE, MMM d   HH:mm");
        overlay(clock,Gravity.TOP|Gravity.RIGHT);
        controls=row();
        controls.setBackgroundColor(0xe6192226);
        controls.setPadding(14,10,14,10);
        button(controls,"Previous",v->move(-1));
        button(controls,"Resume",v->pause(false));
        button(controls,"Next",v->move(1));
        star=button(controls,"☆ Prefer",v->togglePreferred());
        button(controls,"Hide photo",v->hide());
        undo=button(controls,"Undo",v->restore(lastHidden));
        undo.setVisibility(View.GONE);
        button(controls,"Info",v->message(details==null?"No photo loaded":details));
        button(controls,"Settings",v->settings());
        overlay(controls,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        framingBar=row();
        framingBar.setBackgroundColor(0xe6192226);
        fitToggle=button(framingBar,"Fill frame",v->changeFit(false));
        resetFit=button(framingBar,"Use default",v->changeFit(true));
        overlay(framingBar,Gravity.TOP|Gravity.LEFT);
        frame.setOnClickListener(v->pause(!paused));
        setContentView(frame);
        pause(false);
        if(store.damaged) { notice("Cannot read excluded-photos.json • Playback stopped"); pause(true); }
        else if(roots().isEmpty()) { notice("Add a photo folder to begin"); settings(); }
        else scan();
    }
    void overlay(View view,int gravity) {
        frame.addView(view,new FrameLayout.LayoutParams(-2,-2,gravity));
    }
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(focus) getWindow().getDecorView().setSystemUiVisibility(5894);
    }
    protected void onResume() { super.onResume(); active=true; schedule.run(); }
    protected void onPause() {
        active=false;
        ui.removeCallbacks(schedule);
        ui.removeCallbacks(tick);
        due=0;
        super.onPause();
    }
    protected void onDestroy() {
        cancel();
        ui.removeCallbacksAndMessages(null);
        worker.execute(this::disconnect);
        scanner.shutdownNow();
        worker.shutdown();
        super.onDestroy();
    }
    void disconnect() {
        if(nas!=null) try { nas.close(); } catch(Exception ignored) {}
        nas=null;
    }
    Set<String> roots() { return new TreeSet<>(prefs.getStringSet("roots",Collections.emptySet())); }
    void notice(String s) {
        status.setText(s);
        status.setVisibility(s.isEmpty()?View.GONE:View.VISIBLE);
    }
    void toast(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    void message(String s) { new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show(); }
    void pause(boolean value) {
        paused=value;
        controls.setVisibility(value?View.VISIBLE:View.GONE);
        updateFramingBar();
        timer();
    }
    final Runnable schedule=new Runnable(){
        public void run() {
            int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            int start=prefs.getInt("start",22),end=prefs.getInt("end",7);
            boolean dark=prefs.getBoolean("night",false) &&
                (start>end ? hour>=start||hour<end : hour>=start&&hour<end);
            if(dark!=night) {
                night=dark;
                WindowManager.LayoutParams p=getWindow().getAttributes();
                p.screenBrightness=night?0.02f:-1f;
                getWindow().setAttributes(p);
                front.setVisibility(night?View.INVISIBLE:View.VISIBLE);
                back.setVisibility(night?View.INVISIBLE:View.VISIBLE);
            }
            clock.setVisibility(!night&&prefs.getBoolean("clock",false)?View.VISIBLE:View.GONE);
            if(!night && !busy && current==null && !deck.isEmpty() && !paused) move(1);
            else timerIfNeeded();
            ui.postDelayed(this,30000);
        }
    };
    long due;
    void timerIfNeeded() { if(due==0||night) timer(); }
    void timer() {
        ui.removeCallbacks(tick);
        due=0;
        if(active&&!paused&&!busy&&!night&&!deck.isEmpty()) {
            due=prefs.getInt("seconds",15)*1000L;
            ui.postDelayed(tick,due);
        }
    }
    void cancel() {
        generation++;
        ui.removeCallbacks(scanWatch);
        if(scanning!=null) scanning.cancel(true);
        if(work!=null) work.cancel(true);
        ui.removeCallbacks(tick);
        ui.removeCallbacks(retry);
        busy=false;
    }
    void scan() {
        if(store.damaged||roots().isEmpty()) return;
        cancel();
        int token=generation;
        boolean initial=deck.isEmpty();
        unreadable.clear();
        if(current==null) notice("Connecting to photo folders…");
        refresh=Long.MAX_VALUE;
        timer();
        Set<String> sources=roots();
        Set<String> excluded=new HashSet<>(store.hidden);
        if(initial) worker.execute(this::disconnect);
        lastProgress=SystemClock.elapsedRealtime();
        ui.postDelayed(scanWatch,45000);
        scanning=scanner.submit(()->{
            Set<String> found=new LinkedHashSet<>();
            int problems;
            try(Nas search=connect()) {
                problems=search.scan(sources,found,excluded,new Nas.Progress() {
                    long last;
                    int published;
                    public void update(int folders,Set<String> ids) {
                        lastProgress=SystemClock.elapsedRealtime();
                        if(!initial) return;
                        long now=SystemClock.elapsedRealtime();
                        if(now-last<750 && (ids.isEmpty()||published>0||ids.size()!=1)) return;
                        last=now;
                        int size=ids.size();
                        if(size>published && size>=published*2) {
                            List<String> batch=new ArrayList<>(ids);
                            batch.removeAll(excluded);
                            if(!batch.isEmpty()) {
                                published=size;
                                ui.post(()->acceptScan(token,batch,false,false));
                            }
                        }
                        ui.post(()->{
                            if(token==generation && current==null)
                                notice("Scanning folder "+folders+" • "+size+" photos found");
                        });
                    }
                });
                if(search.limited) android.util.Log.i("CharbsPhoto","Using bounded photo sample");
            } catch(Exception|LinkageError|OutOfMemoryError e) {
                android.util.Log.w("CharbsPhoto","Scan failed: "+e.getClass().getName());
                problems=1;
            }
            boolean failed=problems>0;
            android.util.Log.i("CharbsPhoto","Scan finished: "+found.size()+" photos, "+problems+" issues");
            ui.post(()->acceptScan(token,new ArrayList<>(found),true,failed));
        });
    }
    Nas connect() throws Exception {
        return new Nas(Store.open(prefs.getString("login","")),Store.open(prefs.getString("secret","")));
    }
    void acceptScan(int token,List<String> ids,boolean complete,boolean failed) {
        if(token!=generation) return;
        // Preserve the pending rotation choice until its image has been displayed.
        if(busy) {
            ui.postDelayed(()->acceptScan(token,ids,complete,failed),250);
            return;
        }
        if(!complete && refresh!=Long.MAX_VALUE) return;

        if(complete) {
            ui.removeCallbacks(scanWatch);
            refresh=SystemClock.elapsedRealtime()+(failed?300000:1800000);
            if(failed && !deck.isEmpty()) {
                Set<String> merged=new LinkedHashSet<>(ids);
                for(String prior:deck) {
                    if(merged.size()>=PhotoSample.LIMIT) break;
                    merged.add(prior);
                }
                ids.clear();
                ids.addAll(merged);
            }
        }
        ids.removeAll(store.hidden);
        ids.removeAll(unreadable);
        Rotation.includePreferred(ids,preferred,roots(),store.hidden,unreadable);
        // Avoid reopening the same first directory entry on every restart.
        if(!complete && current==null && rotation.allRecent(ids)) return;
        deck.clear();
        deck.addAll(ids);
        rotation.configure(deck,preferred,preferredInterval(),false);
        if(deck.isEmpty()) {
            if(!complete) return;
            notice(failed?"Check Wi-Fi, SMB login and folders • Retrying in 20 s":"No visible photos • Tap for settings");
            ui.postDelayed(retry,failed?20000:60000);
        } else {
            ui.removeCallbacks(retry);
            if(current==null&&!night) move(1);
            else timerIfNeeded();
        }
    }
    void move(int step) {
        if(busy||deck.isEmpty()||night) return;
        if(!paused && SystemClock.elapsedRealtime()>refresh) scan();
        busy=true;
        timer();
        String id=rotation.choose(step,current);
        boolean blur=defaultMode()==Framing.BLUR;
        int sw=screenWidth(),sh=screenHeight();
        int token=generation;
        work=worker.submit(()->{
            try {
                if(nas==null) nas=connect();
                Picture pic=new Picture(nas,id,getCacheDir());
                android.graphics.Bitmap bg=blur?Framing.backdrop(pic.bitmap,sw,sh):null;
                ui.post(()->{
                    if(token!=generation) { pic.bitmap.recycle(); return; }
                    busy=false;
                    if(rotation.shown(id)) memory.record(id,rotation.phase());
                    backdrop=bg;
                    show(id,pic);
                    timer();
                });
            } catch(Exception|LinkageError|OutOfMemoryError e) {
                disconnect();
                ui.post(()->{
                    if(token!=generation) return;
                    busy=false;
                    unreadable.add(id);
                    deck.remove(id);
                    rotation.remove(id);
                    notice("Could not read photo • Retrying");
                    if(deck.isEmpty() && refresh!=Long.MAX_VALUE) ui.postDelayed(retry,20000);
                    else if(!deck.isEmpty() && !paused) ui.postDelayed(tick,2000);
                });
            }
        });
    }
    int screenWidth() { return frame.getWidth()>0?frame.getWidth():getResources().getDisplayMetrics().widthPixels; }
    int screenHeight() { return frame.getHeight()>0?frame.getHeight():getResources().getDisplayMetrics().heightPixels; }
    int defaultMode() {
        return prefs.getInt("displayMode",prefs.getBoolean("fill",false)?Framing.FILL:Framing.FIT);
    }
    void updateFramingBar() {
        framingBar.setVisibility(paused&&current!=null?View.VISIBLE:View.GONE);
        resetFit.setVisibility(current!=null&&prefs.contains("mode/"+current)?View.VISIBLE:View.GONE);
        fitToggle.setText(front.getScaleType()==ImageView.ScaleType.CENTER_CROP?"Fit photo":"Fill frame");
    }
    void changeFit(boolean reset) {
        if(current==null||busy) return;
        String key="mode/"+current;
        if(reset) prefs.edit().remove(key).apply();
        else prefs.edit().putInt(key,front.getScaleType()==ImageView.ScaleType.CENTER_CROP
            ?Framing.FIT:Framing.FILL).apply();
        applyFraming();
    }
    void applyFraming() {
        int mode=prefs.getInt("mode/"+current,defaultMode());
        boolean crop=Framing.crop(mode,imageW,imageH,screenWidth(),screenHeight());
        front.setScaleType(crop?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);
        if(mode==Framing.BLUR && backdrop!=null) {
            android.graphics.drawable.BitmapDrawable bg=new android.graphics.drawable.BitmapDrawable(getResources(),backdrop);
            bg.setFilterBitmap(true);
            bg.setGravity(Gravity.FILL);
            front.setBackground(bg);
        } else front.setBackgroundColor(Color.BLACK);
        updateFramingBar();
    }
    void show(String id,Picture pic) {
        notice("");
        if(current==null) android.util.Log.i("CharbsPhoto","First photo displayed");
        current=id;
        updateStar();
        details=pic.details;
        front.animate().cancel();
        back.animate().cancel();
        frame.removeView(back);
        frame.addView(back,1);
        ImageView old=front;
        front=back;
        back=old;
        imageW=pic.bitmap.getWidth();
        imageH=pic.bitmap.getHeight();
        applyFraming();
        front.setImageBitmap(pic.bitmap);
        front.setAlpha(0f);
        front.animate().alpha(1f).setDuration(650).withEndAction(()->old.setImageDrawable(null)).start();
    }
    void clearPhoto() {
        current=details=null;
        backdrop=null;
        updateFramingBar();
        updateStar();
        for(ImageView view:new ImageView[]{front,back}) {
            view.animate().cancel();
            view.setImageDrawable(null);
            view.setBackgroundColor(Color.TRANSPARENT);
        }
    }
    boolean saveHidden(Set<String> entries) {
        try { store.replace(entries); return true; }
        catch(Exception e) { toast("Unable to save hidden photos"); return false; }
    }
    void updateStar() {
        star.setText(preferred.contains(current)?"★ Preferred":"☆ Prefer");
    }
    void togglePreferred() {
        if(current==null||busy) return;
        if(!preferred.remove(current)) preferred.add(current);
        prefs.edit().putStringSet("preferred",new HashSet<>(preferred)).apply();
        rotation.configure(deck,preferred,preferredInterval(),false);
        updateStar();
    }
    void hide() {
        if(current==null||busy) return;
        Set<String> next=new TreeSet<>(store.hidden);
        next.add(current);
        if(!saveHidden(next)) return;
        lastHidden=current;
        undo.setVisibility(View.VISIBLE);
        deck.remove(current);
        rotation.remove(current);
        clearPhoto();
        if(deck.isEmpty()) { notice("No visible photos • Undo or change settings"); ui.postDelayed(retry,60000); }
        else move(1);
    }
    void restore(String id) {
        Set<String> next=new TreeSet<>(store.hidden);
        if(!next.remove(id)||!saveHidden(next)) return;
        if(id.equals(lastHidden)) undo.setVisibility(View.GONE);
        toast("Photo restored");
        scan();
    }
    LinearLayout row() {
        LinearLayout l=new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    TextView label(String text,int size) {
        TextView t=new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(size);
        t.setText(text);
        t.setPadding(18,12,18,12);
        return t;
    }
    Button button(LinearLayout parent,String text,View.OnClickListener onClick) {
        Button b=new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(0xffa2eadb);
        b.setOnClickListener(onClick);
        parent.addView(b);
        return b;
    }
    void hideKeyboard(View view) {
        InputMethodManager ime=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
        ime.hideSoftInputFromWindow(view.getWindowToken(),0);
    }
    EditText field(LinearLayout parent,String hint,String value,int type) {
        EditText e=new EditText(this);
        e.setHint(hint);
        e.setSingleLine();
        e.setInputType(type);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setOnEditorActionListener((view,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE) return false;
            hideKeyboard(view);
            return true;
        });
        e.setText(value);
        e.setSaveEnabled(false);
        parent.addView(e,new LinearLayout.LayoutParams(0,-2,1));
        return e;
    }
    CheckBox check(LinearLayout parent,String title,String key,boolean def) {
        CheckBox box=new CheckBox(this);
        box.setText(title);
        box.setChecked(prefs.getBoolean(key,def));
        parent.addView(box);
        return box;
    }
    int number(EditText e,int min,int max) {
        int n=Integer.parseInt(e.getText().toString());
        if(n<min||n>max) throw new IllegalArgumentException();
        return n;
    }
    String source(EditText host,EditText share,EditText folder) {
        String h=host.getText().toString().trim(),s=share.getText().toString().trim();
        if(!h.matches("[a-zA-Z0-9._-]+(:[0-9]{1,5})?")||s.isEmpty()||s.contains("/")||s.contains("\\"))
            throw new IllegalArgumentException();
        return Nas.path(h+"/"+s+"/"+folder.getText());
    }
    void systemPanel(String action) {
        try { startActivity(new Intent(action)); }
        catch(ActivityNotFoundException | SecurityException e) { toast("System settings unavailable"); }
    }
    void settings() {
        pause(true);
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=row();
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(24,8,24,10);
        scroll.addView(form);
        Set<String> sources=roots();
        String[] seed=sources.isEmpty()?new String[]{"",""}:sources.iterator().next().split("/");
        form.addView(label("Photo folders   /   SMB2",20));
        LinearLayout address=row(),login=row(),actions=row(),folders=row(),options=row(),display=row(),frequency=row(),hours=row(),files=row();
        folders.setOrientation(LinearLayout.VERTICAL);
        for(View v:new View[]{address,login,actions,folders,options,display,frequency,hours,files}) form.addView(v);
        EditText host=field(address,"NAS address",seed[0],1);
        EditText share=field(address,"Share",seed[1],1);
        EditText folder=field(address,"Folder (blank for root)","",1);
        String account="";
        try { account=Store.open(prefs.getString("login","")); } catch(Exception e) { toast("Enter your credentials again"); }
        EditText user=field(login,"Username",account,1);
        EditText pass=field(login,"Password (blank keeps saved)","",129);
        Runnable redraw=()->{
            folders.removeAllViews();
            for(String id:new TreeSet<>(sources)) {
                LinearLayout line=row();
                button(line,"Remove",v->{ sources.remove(id); folders.removeView(line); });
                line.addView(label(id,16));
                folders.addView(line);
            }
        };
        redraw.run();
        button(actions,"Browse",v->{
            try { browse(source(host,share,folder),user.getText().toString(),pass.getText().toString(),folder); }
            catch(Exception e) { toast("Enter NAS address and share first"); }
        });
        button(actions,"Add folder",v->{
            try { sources.add(source(host,share,folder)); redraw.run(); }
            catch(Exception e) { toast("Invalid server, share or folder"); }
        });
        actions.addView(label("Includes subfolders",15));
        options.addView(label("Seconds",16));
        EditText seconds=field(options,"Interval",""+prefs.getInt("seconds",15),2);
        display.addView(label("Default photo display",16));
        Spinner modes=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,Framing.NAMES);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        modes.setAdapter(adapter);
        modes.setSelection(defaultMode());
        display.addView(modes,new LinearLayout.LayoutParams(0,-2,1));
        CheckBox time=check(options,"Clock","clock",false),
            boot=check(options,"Start at boot","boot",true);
        frequency.addView(label("Show a preferred photo every",16));
        EditText every=field(frequency,"10",""+preferredInterval(),InputType.TYPE_CLASS_NUMBER);
        frequency.addView(label("photos   •   0 = off   •   ★ "+preferred.size()+" preferred",16));
        CheckBox nightMode=check(hours,"Dim at night","night",false);
        hours.addView(label("From hour",16));
        EditText start=field(hours,"22",""+prefs.getInt("start",22),2);
        hours.addView(label("Until hour",16));
        EditText end=field(hours,"7",""+prefs.getInt("end",7),2);
        button(files,"Hidden photos",v->manage());
        button(files,"Import JSON",v->document(false));
        button(files,"Export JSON",v->document(true));
        LinearLayout system=row();
        form.addView(system);
        button(system,"Android Home app",v->systemPanel(android.provider.Settings.ACTION_HOME_SETTINGS));
        button(system,"Wi-Fi",v->systemPanel(android.provider.Settings.ACTION_WIFI_SETTINGS));
        system.addView(label("Home opens at startup even if Start at boot is off.",14));
        LinearLayout title=row();
        title.setPadding(18,8,18,0);
        title.addView(label("CharbsPhoto   /   Settings",20),new LinearLayout.LayoutParams(0,-2,1));
        button(title,"Hide keyboard",this::hideKeyboard);
        AlertDialog d=new AlertDialog.Builder(this).setCustomTitle(title)
            .setView(scroll).setPositiveButton("Save and play",null).setNegativeButton("Cancel",null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        d.show();
        d.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,WindowManager.LayoutParams.FLAG_SECURE);
        d.getWindow().setLayout((int)(getResources().getDisplayMetrics().widthPixels*.86),-2);
        d.getButton(-1).setOnClickListener(v->{
            try {
                if(sources.isEmpty()) sources.add(source(host,share,folder));
                String name=user.getText().toString().trim();
                String password=pass.getText().toString();
                if(name.isEmpty() || (password.isEmpty()&&!prefs.contains("secret"))) {
                    toast("Enter username and password"); return;
                }
                int from=number(start,0,23),until=number(end,0,23);
                if(nightMode.isChecked() && from==until) throw new IllegalArgumentException();
                SharedPreferences.Editor edit=prefs.edit().putStringSet("roots",new HashSet<>(sources))
                    .putInt("every",number(every,0,9999)).remove("preferredPercent").putInt("seconds",number(seconds,2,86400)).putInt("start",from).putInt("end",until)
                    .putBoolean("night",nightMode.isChecked()).putInt("displayMode",modes.getSelectedItemPosition())
                    .putBoolean("clock",time.isChecked()).putBoolean("boot",boot.isChecked())
                    .putString("login",Store.seal(name));
                if(!password.isEmpty()) edit.putString("secret",Store.seal(password));
                edit.apply();
                Boot.markSeen(this);
                d.dismiss();
                clearPhoto();
                deck.clear();
                rotation.configure(deck,preferred,preferredInterval(),true);
                ui.removeCallbacks(schedule);
                schedule.run();
                pause(false);
                scan();
            } catch(IllegalArgumentException e) { toast("Check folder, seconds (2–86400), preferred interval (0–9999) and hours (0–23)"); }
            catch(Exception e) { toast("Android Keystore unavailable. Credentials were not saved."); }
        });
    }
    void browse(String dir,String user,String password,EditText target) {
        ProgressDialog progress=ProgressDialog.show(this,"Photo folders","Connecting…",true,true);
        Future<?> job=worker.submit(()->{
            try(Nas connection=new Nas(user,password.isEmpty()?Store.open(prefs.getString("secret","")):password)) {
                List<String> dirs=connection.list(dir);
                ui.post(()->{
                    if(!progress.isShowing()||isDestroyed()) return;
                    progress.dismiss();
                    String[] names=new String[dirs.size()];
                    for(int i=0;i<names.length;i++) names[i]=dirs.get(i).substring(dir.length()+1);
                    String[] parts=dir.split("/",3);
                    AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(dir)
                        .setItems(names,(d,i)->browse(dirs.get(i),user,password,target))
                        .setPositiveButton("Select folder",(d,i)->target.setText(parts.length==3?parts[2]:""))
                        .setNegativeButton("Cancel",null);
                    if(parts.length==3) b.setNeutralButton("Up",(d,i)->browse(dir.substring(0,dir.lastIndexOf('/')),user,password,target));
                    b.show();
                });
            } catch(Exception|LinkageError e) {
                ui.post(()->{ if(progress.isShowing()) { progress.dismiss(); toast("Cannot browse. Check address, signing and login."); } });
            }
        });
        progress.setOnCancelListener(d->job.cancel(true));
    }
    void manage() {
        String[] ids=store.hidden.toArray(new String[0]);
        if(ids.length==0) { toast("No hidden photos"); return; }
        new AlertDialog.Builder(this).setTitle("Tap a photo to restore")
            .setItems(ids,(d,i)->restore(ids[i])).setNegativeButton("Close",null).show();
    }
    void document(boolean export) {
        Intent i=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(export?"application/json":"*/*");
        if(export) i.putExtra(Intent.EXTRA_TITLE,"excluded-photos.json");
        try { startActivityForResult(i,export?1:2); }
        catch(ActivityNotFoundException e) { toast("No system document picker. Use ADB backup instructions."); }
    }
    protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null) return;
        Set<String> snapshot=new TreeSet<>(store.hidden);
        worker.execute(()->{
            try {
                if(code==1) {
                    try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")) {
                        out.write(Store.json(snapshot));
                    }
                    ui.post(()->toast("Hidden photos exported"));
                } else {
                    try(InputStream in=getContentResolver().openInputStream(data.getData())) {
                        Set<String> imported=Store.read(in);
                        ui.post(()->{
                            imported.addAll(store.hidden);
                            if(saveHidden(imported)) { clearPhoto(); deck.clear(); scan(); toast("Hidden photos merged"); }
                        });
                    }
                }
            } catch(Exception e) { ui.post(()->toast("Could not read or write JSON")); }
        });
    }
}
