package photo.charbs;

import java.util.*;

/** Rotate each shuffled pool independently. Only successfully shown new slides count. */
final class Rotation {
    private final List<String> ordinary=new ArrayList<>(), stars=new ArrayList<>();
    private final List<String> history=new ArrayList<>();
    private int position=-1, count, nextPosition, cadence=5;

    void configure(Collection<String> visible,Set<String> preferred,int every,boolean restart) {
        ordinary.clear();
        stars.clear();
        for(String id:visible) (preferred.contains(id)?stars:ordinary).add(id);
        Collections.shuffle(ordinary);
        Collections.shuffle(stars);
        cadence=every;
        if(restart) {
            history.clear();
            position=-1;
            count=0;
        } else {
            Set<String> valid=new HashSet<>(visible);
            for(int i=history.size()-1;i>=0;i--) if(!valid.contains(history.get(i))) {
                history.remove(i);
                if(i<=position) position--;
            }
        }
    }
    void remove(String id) {
        ordinary.remove(id);
        stars.remove(id);
        for(int i=history.size()-1;i>=0;i--) if(history.get(i).equals(id)) {
            history.remove(i);
            if(i<=position) position--;
        }
    }
    String choose(int step,String current) {
        nextPosition=position+step;
        if(nextPosition>=0 && nextPosition<history.size()) return history.get(nextPosition);
        if(step<0 && position==0) { nextPosition=0; return history.get(0); }
        nextPosition=history.size();
        boolean special=ordinary.isEmpty() || (!stars.isEmpty() && (count+1)%cadence==0);
        List<String> pool=special?stars:ordinary;
        if(pool.size()>1 && pool.get(0).equals(current)) Collections.swap(pool,0,1);
        String id=pool.remove(0);
        pool.add(id);
        return id;
    }
    void shown(String id) {
        if(nextPosition==history.size()) {
            count=(count+1)%cadence;
            history.add(id);
            if(history.size()>100) { history.remove(0); nextPosition--; }
        }
        position=nextPosition;
    }
}
