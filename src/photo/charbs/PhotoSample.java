package photo.charbs;

import java.util.*;

/** Reservoir sampling across unique directory entries without retaining every path. */
final class PhotoSample {
    static final int LIMIT=30000;
    private final List<String> slots=new ArrayList<>();
    private final Random random;
    private final Set<String> skip;
    final Set<String> paths;
    int seen;

    PhotoSample(Set<String> paths,Set<String> skip,Random random) {
        this.paths=paths;
        this.skip=skip;
        this.random=random;
    }

    void visit(String id) {
        if(skip.contains(id) || paths.contains(id)) return;
        seen++;
        if(slots.size()<LIMIT) {
            slots.add(id);
            paths.add(id);
        } else {
            int slot=random.nextInt(seen);
            if(slot<LIMIT) {
                paths.remove(slots.set(slot,id));
                paths.add(id);
            }
        }
    }
}
