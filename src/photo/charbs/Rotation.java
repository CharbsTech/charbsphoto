package photo.charbs;

import java.util.*;

/** Only successfully displayed new slides consume a slot in the mix. */
final class Rotation {
    private final ArrayDeque<String> ordinary=new ArrayDeque<>(), stars=new ArrayDeque<>();
    private final List<String> history=new ArrayList<>();
    private final LinkedHashSet<String> recent=new LinkedHashSet<>();
    private int position=-1, nextPosition, interval, phase;
    private static final int MEMORY_LIMIT=60000;
    private ArrayDeque<String> pending;

    static int fromPercent(int percent) {
        return percent<=0 ? 0 : Math.max(1,Math.round(100f/percent));
    }

    // Stars are saved paths, not scan results. Only request paths on active sources.
    static void includePreferred(Collection<String> ids,Set<String> preferred,
                                 Set<String> roots,Set<String> hidden,Set<String> failed) {
        Set<String> known=new HashSet<>(ids);
        for(String id:preferred) {
            if(known.contains(id)||hidden.contains(id)||failed.contains(id)) continue;
            for(String root:roots) {
                if(id.startsWith(root+"/")) {
                    ids.add(id);
                    break;
                }
            }
        }
    }

    void remember(String id) {
        recent.remove(id);
        recent.add(id);
        if(recent.size()>MEMORY_LIMIT) recent.remove(recent.iterator().next());
    }
    boolean allRecent(Collection<String> ids) { return recent.containsAll(ids); }
    void restorePhase(int saved) { phase=saved>=0 && saved<9999?saved:0; }
    int phase() { return phase; }

    void configure(Collection<String> visible,Set<String> preferred,int every,boolean restart) {
        pending=null;
        ordinary.clear();
        stars.clear();
        Set<String> valid=new HashSet<>(visible);
        // Put unseen photos first and return repeats in least-recently-shown order.
        List<String> fresh=new ArrayList<>();
        for(String id:valid) if(!recent.contains(id)) fresh.add(id);
        Collections.shuffle(fresh);
        for(String id:fresh) (preferred.contains(id)?stars:ordinary).addLast(id);
        for(String id:recent) if(valid.contains(id))
            (preferred.contains(id)?stars:ordinary).addLast(id);
        interval=every;
        if(phase>=interval) phase=0;
        if(restart) {
            history.clear();
            position=-1;
            phase=0;
        } else {
            for(int i=history.size()-1;i>=0;i--) if(!valid.contains(history.get(i))) {
                history.remove(i);
                if(i<=position) position--;
            }
        }
    }
    void remove(String id) {
        ordinary.remove(id);
        stars.remove(id);
        pending=null;
        for(int i=history.size()-1;i>=0;i--) if(history.get(i).equals(id)) {
            history.remove(i);
            if(i<=position) position--;
        }
    }
    String choose(int step,String current) {
        pending=null;
        nextPosition=position+step;
        if(nextPosition>=0 && nextPosition<history.size()) return history.get(nextPosition);
        if(step<0 && position==0) { nextPosition=0; return history.get(0); }
        nextPosition=history.size();
        boolean special=ordinary.isEmpty() || (!stars.isEmpty() && interval>0 && phase+1>=interval);
        pending=special?stars:ordinary;
        if(pending.size()>1 && pending.getFirst().equals(current))
            pending.addLast(pending.removeFirst());
        return pending.getFirst();
    }
    boolean shown(String id) {
        boolean fresh=pending!=null;
        if(fresh) {
            pending.addLast(pending.removeFirst());
            pending=null;
            phase=interval==0?0:(phase+1)%interval;
            remember(id);
            history.add(id);
            if(history.size()>100) { history.remove(0); nextPosition--; }
        }
        position=nextPosition;
        return fresh;
    }
}
