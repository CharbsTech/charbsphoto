package photo.charbs;

import android.graphics.*;

final class Framing {
    static final int FIT=0, FILL=1, SMART=2, BLUR=3;
    static final String[] NAMES={"Fit","Fill","Smart Fit","Blurred background"};

    static boolean crop(int mode,int w,int h,int screenW,int screenH) {
        if(mode!=SMART) return mode==FILL;
        if(w<=h || screenW<=0 || screenH<=0) return false;
        long a=(long)w*screenH,b=(long)h*screenW;
        return 100*Math.min(a,b)>95*Math.max(a,b);
    }

    // Blur a tiny center crop on the decode worker. Only the background is dimmed.
    static Bitmap backdrop(Bitmap src,int sw,int sh) {
        int w=64,h=Math.max(1,Math.round(64f*sh/sw));
        Bitmap bg=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bg);
        canvas.drawColor(Color.BLACK);
        float scale=Math.max((float)w/src.getWidth(),(float)h/src.getHeight());
        float x=(w-src.getWidth()*scale)/2,y=(h-src.getHeight()*scale)/2;
        canvas.drawBitmap(src,null,new RectF(x,y,w-x,h-y),new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] pixels=new int[w*h],temp=new int[w*h];
        bg.getPixels(pixels,0,w,0,0,w,h);
        for(int pass=0;pass<4;pass++) {
            for(int i=0;i<pixels.length;i++) {
                int r=0,g=0,b=0;
                for(int k=-4;k<=4;k++) {
                    int j=pass%2==0 ? i-i%w+Math.max(0,Math.min(w-1,i%w+k))
                        : i%w+w*Math.max(0,Math.min(h-1,i/w+k));
                    int c=pixels[j];
                    r+=Color.red(c); g+=Color.green(c); b+=Color.blue(c);
                }
                temp[i]=Color.rgb(r/9,g/9,b/9);
            }
            int[] swap=pixels; pixels=temp; temp=swap;
        }
        bg.setPixels(pixels,0,w,0,0,w,h);
        canvas.drawColor(0x66000000);
        return bg;
    }
}
