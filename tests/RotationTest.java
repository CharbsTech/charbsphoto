package photo.charbs;

import java.util.*;

public class RotationTest {
    static void check(boolean condition,String message) {
        if(!condition) throw new AssertionError(message);
    }
    static String next(Rotation r) {
        String id=r.choose(1,null);
        check(r.shown(id),"Expected a new selection");
        return id;
    }

    public static void main(String[] args) {
        List<String> two=Arrays.asList("a","b");
        Set<String> preferred=Collections.singleton("b");
        Rotation r=new Rotation();
        check(Rotation.fromPercent(10)==10 && Rotation.fromPercent(0)==0 &&
              Rotation.fromPercent(50)==2 && Rotation.fromPercent(100)==1,"Legacy frequency");
        for(int every:new int[]{0,1,2,3,5,10,17,99,101,9999}) {
            r.configure(two,preferred,every,true);
            for(int i=1;i<=20000;i++) {
                if(i%113==0) r.configure(two,preferred,every,false);
                check(next(r).equals("b")== (every>0 && i%every==0),"Interval drift at "+every+", slide "+i);
            }
        }
        System.out.println("PASS: 200,000 slides at 10 intervals with refreshes");
        r.configure(two,preferred,2,true);
        next(r); next(r);
        int phase=r.phase();
        String back=r.choose(-1,"b");
        check(back.equals("a")&&!r.shown(back),"Previous");
        String forward=r.choose(1,back);
        check(forward.equals("b")&&!r.shown(forward)&&r.phase()==phase,"Replay advanced mix");
        r.remove("b");
        check(next(r).equals("a")&&next(r).equals("a"),"Empty preferred fallback");
        r.configure(Collections.singleton("b"),preferred,0,true);
        check(next(r).equals("b"),"Empty regular fallback");
        r.configure(Arrays.asList("a","b","c"),new HashSet<>(Arrays.asList("b","c")),2,true);
        next(r);
        String failed=r.choose(1,"a");
        r.remove(failed);
        check(!next(r).equals("a"),"Failed read consumed preferred slot");
        System.out.println("PASS: previous/next, missing pools and failed reads");

        String root="server/share/Family";
        Set<String> sample=new LinkedHashSet<>();
        Set<String> hidden=Collections.singleton(root+"/hidden.jpg");
        PhotoSample sampler=new PhotoSample(sample,hidden,new Random(7));
        sampler.visit(root+"/hidden.jpg");
        for(int i=0;i<100000;i++) sampler.visit(root+"/"+i+".jpg");
        check(sample.size()==30000 && sampler.seen==100000,"Sample bounds");
        int late=0;
        for(int i=90000;i<100000;i++) if(sample.contains(root+"/"+i+".jpg")) late++;
        check(late>2600 && late<3400,"Biased sample");
        List<String> deck=new ArrayList<>(sample);
        String outside=root+"/other/extra.jpg";
        String inside=deck.get(0);
        Set<String> stars=new HashSet<>(Arrays.asList(inside,outside,root+"/hidden.jpg",
            root+"/gone.jpg",root+"Album/wrong.jpg","other/share/Family/wrong.jpg"));
        Rotation.includePreferred(deck,stars,Collections.singleton(root),hidden,
            Collections.singleton(root+"/gone.jpg"));
        check(deck.size()==30001 && deck.contains(outside),"Star filtering");
        r=new Rotation();
        r.configure(deck,stars,1,true);
        check(new HashSet<>(Arrays.asList(next(r),next(r))).equals(
            new HashSet<>(Arrays.asList(inside,outside))),"Star outside scan");
        System.out.println("PASS: 100,000 files, "+late+" from last 10,000, outside stars and hidden/failed/removed sources");

        r=new Rotation();
        r.configure(deck,stars,0,true);
        Set<String> played=new HashSet<>();
        for(int i=0;i<29999;i++) {
            if(i%2000==0) r.configure(deck,stars,0,false);
            check(played.add(next(r)),"Premature repeat at "+i);
        }
        check(played.size()==29999,"Missed regular photos");
        System.out.println("PASS: 29,999 unique regular slides across 15 refreshes");

        Rotation restart=new Rotation();
        for(int i=0;i<512;i++) restart.remember(deck.get(i));
        restart.restorePhase(3);
        check(restart.allRecent(deck.subList(0,512)),"Startup batch");
        restart.configure(deck,Collections.singleton(outside),4,false);
        check(next(restart).equals(outside),"Lost mix position");
        String fresh=next(restart);
        check(!deck.subList(0,512).contains(fresh),"Repeated after restart");
        System.out.println("PASS: restored history and interval position");
    }
}
