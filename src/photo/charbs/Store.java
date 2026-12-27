package photo.charbs;
import android.content.*;
import android.security.keystore.*;
import android.util.AtomicFile;
import android.util.Base64;
import java.io.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

final class Store {
    final SharedPreferences prefs;
    final AtomicFile file;
    final Set<String> hidden=new TreeSet<>();
    boolean damaged;

    Store(Context c) {
        prefs=c.getSharedPreferences("frame",0);
        file=new AtomicFile(new File(c.getFilesDir(),"excluded-photos.json"));
        try(InputStream in=file.openRead()) { hidden.addAll(read(in)); }
        catch(FileNotFoundException ignored) {}
        catch(Exception e) { damaged=true; }
    }
    static Set<String> read(InputStream in) throws Exception {
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        byte[] b=new byte[8192];
        int n;
        while((n=in.read(b))!=-1) {
            if(buf.size()+n>4194304) throw new IOException();
            buf.write(b,0,n);
        }
        JSONArray a=new JSONArray(buf.toString("UTF-8"));
        Set<String> result=new TreeSet<>();
        for(int i=0;i<a.length();i++) {
            String id=Nas.path((String)a.get(i));
            if(id.split("/").length<3) throw new IOException();
            result.add(id);
        }
        return result;
    }
    static byte[] json(Set<String> ids) throws Exception {
        byte[] data=new JSONArray(ids).toString(2).getBytes("UTF-8");
        if(data.length>4194304) throw new IOException();
        return data;
    }
    void replace(Set<String> ids) throws Exception {
        if(damaged) throw new IOException();
        byte[] data=json(ids);
        FileOutputStream out=file.startWrite();
        try { out.write(data); file.finishWrite(out); }
        catch(Exception e) { file.failWrite(out); throw e; }
        hidden.clear();
        hidden.addAll(ids);
    }

    private static SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        String alias="frame-login";
        if(store.containsAlias(alias)) return (SecretKey)store.getKey(alias,null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return gen.generateKey();
    }
    static String seal(String value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        byte[] enc=c.doFinal(value.getBytes("UTF-8"));
        return Base64.encodeToString(c.getIV(),2)+"."+Base64.encodeToString(enc,2);
    }
    static String open(String value) throws Exception {
        if(value.isEmpty()) return "";
        String[] parts=value.split("\\.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],2)));
        return new String(c.doFinal(Base64.decode(parts[1],2)),"UTF-8");
    }
}
