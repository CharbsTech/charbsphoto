package photo.charbs;

import java.io.*;
import java.util.*;
import java.security.Provider;
import jcifs.*;
import jcifs.config.PropertyConfiguration;
import jcifs.context.BaseContext;
import jcifs.smb.*;

final class Nas implements AutoCloseable {
    static {
        // NTLM needs MD4. Register only that BC digest with jcifs, never globally.
        Provider digest = new Provider("FrameDigest",1.0,"NTLM digest") {};
        digest.put("MessageDigest.MD4","org.bouncycastle.jcajce.provider.digest.MD4$Digest");
        try { jcifs.util.Crypto.initProvider(digest); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    private final CIFSContext context;
    boolean limited;
    Nas(String user,String password) throws Exception {
        Properties p = new Properties();
        String prefix="jcifs.smb.client.";
        p.setProperty(prefix+"disallowCompound","Smb2SessionSetupRequest,Smb2TreeConnectRequest,Smb2CreateRequest,Smb2CloseRequest,Smb2QueryDirectoryRequest");
        p.setProperty(prefix+"minVersion","SMB202");
        p.setProperty(prefix+"maxVersion","SMB210");
        p.setProperty(prefix+"signingEnforced","true");
        p.setProperty(prefix+"connTimeout","6000");
        p.setProperty(prefix+"responseTimeout","12000");
        p.setProperty(prefix+"soTimeout","15000");
        p.setProperty("jcifs.resolveOrder","DNS");
        int cut=user.indexOf('\\');
        context=new BaseContext(new PropertyConfiguration(p)).withCredentials(
            new NtlmPasswordAuthenticator(cut<0?"":user.substring(0,cut),user.substring(cut+1),password));
    }
    public void close() throws Exception { context.close(); }

    static String path(String raw) {
        String[] parts=raw.trim().replace('\\','/').replaceAll("^/+|/+$","").split("/+");
        if(parts.length<2 || !parts[0].matches("[A-Za-z0-9._-]+(:[0-9]{1,5})?")) throw new IllegalArgumentException();
        for(String s:parts) if(s.equals(".")||s.equals("..")||s.contains("?")||s.indexOf(0)>=0)
            throw new IllegalArgumentException();
        parts[0]=parts[0].toLowerCase(Locale.ROOT);
        parts[1]=parts[1].toLowerCase(Locale.ROOT);
        StringBuilder result=new StringBuilder(parts[0]); for(int i=1;i<parts.length;i++) result.append("/").append(parts[i]); return result.toString();
    }

    private static final java.util.regex.Pattern IMAGE=java.util.regex.Pattern.compile("(?i).+\\.(jpg|jpeg|png|webp)");
    interface Progress { void update(int folders,Set<String> photos); }
    List<String> list(String dir) throws Exception {
        return list(dir,null,0,null);
    }
    private List<String> list(String dir, PhotoSample sample,int count,Progress progress) throws Exception {
        List<String> folders=new ArrayList<>();
        try(SmbFile root=new SmbFile("smb://"+dir+"/",context);
            CloseableIterator<SmbResource> entries=root.children()) {
            int processed=0;
            while(entries.hasNext()) try(SmbResource file=entries.next()) {
                if(Thread.interrupted()) throw new InterruptedException();
                if(progress!=null && ++processed%64==0) progress.update(count,sample.paths);
                String name=file.getName();
                if(name.startsWith(".") || (file.getAttributes() & 0x400)!=0) continue;
                if(name.endsWith("/")) folders.add(dir+"/"+name.substring(0,name.length()-1));
                else if(sample!=null && IMAGE.matcher(name).matches())
                {
                    sample.visit(dir+"/"+name);
                    if(progress!=null && sample.seen==1) progress.update(count,sample.paths);
                }
            }
        }
        Collections.sort(folders);
        return folders;
    }

    int scan(Collection<String> roots,Set<String> photos) throws Exception {
        return scan(roots,photos,Collections.emptySet(),null);
    }
    int scan(Collection<String> roots,Set<String> photos,Set<String> skip,Progress progress) throws Exception {
        Set<String> visited=new HashSet<>();
        List<String> todo=new ArrayList<>(roots);
        Random random=new Random();
        PhotoSample sample=new PhotoSample(photos,skip,random);
        limited=false;
        int errors=0;
        while(!todo.isEmpty() && visited.size()<10000) {
            if(Thread.interrupted()) throw new InterruptedException();
            Collections.swap(todo,random.nextInt(todo.size()),todo.size()-1);
            String dir=todo.remove(todo.size()-1);
            if(!visited.add(dir)) continue;
            if(progress!=null) progress.update(visited.size(),photos);
            try { todo.addAll(list(dir,sample,visited.size(),progress)); }
            catch(IOException ex) {
                android.util.Log.w("CharbsPhoto","Folder unavailable: "+ex.getClass().getSimpleName());
                if(++errors>=5) break;
            }
        }
        limited=sample.seen>PhotoSample.LIMIT || visited.size()>=10000;
        return errors;
    }

    void fetch(String id,File dest) throws Exception {
        try(SmbFile f=new SmbFile("smb://"+id,context);
            InputStream in=f.getInputStream(); OutputStream out=new FileOutputStream(dest)) {
            byte[] bytes=new byte[65536];
            long remaining=f.length();
            if(remaining<=0 || remaining>64*1024*1024) throw new IOException("Invalid length");
            while(remaining>0) {
                int n=in.read(bytes,0,(int)Math.min(remaining,bytes.length));
                if(n<=0) throw new EOFException();
                remaining-=n;
                out.write(bytes,0,n);
            }
        }
    }
}
