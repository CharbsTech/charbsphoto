package photo.charbs;
import android.graphics.*;
import android.media.ExifInterface;
import java.io.*;

final class Picture {
    final Bitmap bitmap;
    final String details;
    Picture(Nas nas,String id,File cache) throws Exception {
        File f=new File(cache,"slide.tmp");
        try {
            nas.fetch(id,f);
            String path=f.getPath();
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(path,o);
            int w=o.outWidth,h=o.outHeight;
            if(w<=0||h<=0) throw new IOException();
            int orientation=1;
            String date=null;
            if("image/jpeg".equals(o.outMimeType)) try {
                ExifInterface ex=new ExifInterface(path);
                orientation=ex.getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
                date=ex.getAttribute(ExifInterface.TAG_DATETIME);
            } catch(IOException ignored) {}
            details=id+"\n"+w+" × "+h+(date==null?"":"\n"+date);
            o.inJustDecodeBounds=false;
            o.inPreferredConfig=Bitmap.Config.RGB_565;
            o.inSampleSize=1;
            while(w/o.inSampleSize>2560 || h/o.inSampleSize>2560 ||
                (long)(w/o.inSampleSize)*(h/o.inSampleSize)>3200000) o.inSampleSize*=2;
            Bitmap raw=BitmapFactory.decodeFile(path,o);
            if(raw==null) throw new IOException();
            Matrix m=new Matrix();
            switch(orientation) {
                case 2: m.setScale(-1,1); break;
                case 3: m.setRotate(180); break;
                case 4: m.setScale(1,-1); break;
                case 5: m.setRotate(90); m.postScale(-1,1); break;
                case 6: m.setRotate(90); break;
                case 7: m.setRotate(-90); m.postScale(-1,1); break;
                case 8: m.setRotate(-90); break;
            }
            bitmap=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,true);
            if(raw!=bitmap) raw.recycle();
        } finally { f.delete(); }
    }
}
