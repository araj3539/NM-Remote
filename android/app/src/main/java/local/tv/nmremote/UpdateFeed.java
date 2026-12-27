package local.tv.nmremote;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.IntConsumer;
import javax.net.ssl.HttpsURLConnection;

/** Public GitHub requests use no catalogue credentials. Only the version selects the APK location. */
class UpdateFeed {
    static final String FEED="https://raw.githubusercontent.com/araj3539/NM-Remote/main/android/update.json";
    static final String RELEASES="https://github.com/araj3539/NM-Remote/releases/download/android-v";
    static final long MAX_SIZE=64L*1024*1024;
    private static final Set<String> HOSTS=new HashSet<>(Arrays.asList(
        "github.com","release-assets.githubusercontent.com","objects.githubusercontent.com",
        "github-releases.githubusercontent.com"));

    record Release(int code,String version,long bytes,String sha256,String notes) {
        String url(){return RELEASES+version+"/NM-Remote-Android-"+version+".apk";}
        boolean newerThan(int installed){return code>installed;}
    }

    static Release parse(String source)throws Exception {
        JSONObject json=new JSONObject(source);
        String name=json.getString("versionName");
        long code=json.getLong("versionCode"), size=json.getLong("size");
        String digest=json.getString("sha256").toLowerCase(Locale.ROOT);
        String notes=json.optString("notes","");
        if(!name.matches("[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}") || code<1 || code>Integer.MAX_VALUE
            || size<1 || size>MAX_SIZE || !digest.matches("[a-f0-9]{64}") || notes.length()>1200)
            throw new IOException("Invalid Android release");
        return new Release((int)code,name,size,digest,notes);
    }

    String read()throws IOException {
        byte[] data=Service.fetch(FEED,Collections.singletonMap("Accept","application/json"),10000,16384);
        return new String(data,StandardCharsets.UTF_8);
    }

    static boolean allowed(URL url) {
        return "https".equals(url.getProtocol()) && HOSTS.contains(url.getHost()) &&
            url.getUserInfo()==null && url.getPort()==-1 && url.getRef()==null;
    }

    void download(Release release,File target,IntConsumer progress)throws Exception {
        URL url=new URL(release.url());
        for(int redirects=0;redirects<=4;redirects++){
            if(!allowed(url))throw new IOException("Unexpected download host");
            HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("User-Agent","NMRemote-Android");
                connection.setRequestProperty("Accept-Encoding","identity");
                int status=connection.getResponseCode();
                if(status==301 || status==302 || status==303 || status==307 || status==308){
                    String location=connection.getHeaderField("Location");
                    if(location==null)throw new IOException();
                    url=new URL(url,location);
                    continue;
                }
                long length=connection.getContentLengthLong();
                if(status!=200 || (length>=0 && length!=release.bytes()))throw new IOException();
                try(InputStream input=connection.getInputStream()){
                    copyVerified(input,target,release,progress);
                }
                return;
            } finally {connection.disconnect();}
        }
        throw new IOException("Too many redirects");
    }

    static void copyVerified(InputStream input,File target,Release release,IntConsumer progress)throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        boolean valid=false;
        try {
            long count=0;
            int last=-1;
            try(OutputStream output=new BufferedOutputStream(new FileOutputStream(target))){
                byte[] buf=new byte[32768];
                int n;
                while((n=input.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                    count+=n;
                    if(count>release.bytes())throw new IOException("Unexpected APK size");
                    output.write(buf,0,n);
                    md.update(buf,0,n);
                    int percent=(int)(100*count/release.bytes());
                    if(percent!=last){progress.accept(percent);last=percent;}
                }
            }
            StringBuilder hex=new StringBuilder();
            for(byte b:md.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
            if(count!=release.bytes() || !release.sha256().contentEquals(hex))throw new IOException("Invalid APK");
            valid=true;
        } finally { if(!valid)target.delete(); }
    }
}
