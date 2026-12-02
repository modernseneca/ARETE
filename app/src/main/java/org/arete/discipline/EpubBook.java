package org.arete.discipline;
import android.text.Html;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;
import org.xml.sax.InputSource;
import org.json.*;
import java.nio.charset.StandardCharsets;
/** Text-first DRM-free EPUB reader. No WebView, scripts, remote images or extracted ZIP paths. */
final class EpubBook {
    static final int MAX_FILE=20*1024*1024, MAX_UNPACKED=48*1024*1024, MAX_ENTRY=8*1024*1024;
    static byte[] read(InputStream in,int max)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] b=new byte[8192];
        int n;
        while((n=in.read(b))!=-1) {
            if(n>max-out.size())throw new IOException("File exceeds the supported size");
            out.write(b,0,n);
        }
        return out.toByteArray();
    }
    static Document xml(byte[] b)throws Exception {
        if(b==null)throw new IOException("EPUB metadata is missing");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setExpandEntityReferences(false);
        try {
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        }
        catch(Exception ignored) {
        }
        try {
            f.setFeature("http://xml.org/sax/features/external-general-entities",false);
        }
        catch(Exception ignored) {
        }
        try {
            f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        }
        catch(Exception ignored) {
        }
        String source=new String(b,StandardCharsets.UTF_8);
        if(source.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")||source.toUpperCase(Locale.ROOT).contains("<!ENTITY"))throw new IOException("Unsupported EPUB metadata declaration");
        DocumentBuilder builder=f.newDocumentBuilder();
        builder.setEntityResolver((publicId,systemId)->new InputSource(new StringReader("")));
        return builder.parse(new ByteArrayInputStream(b));
    }
    static NodeList nodes(Document d,String name) {
        NodeList a=d.getElementsByTagNameNS("*",name);
        return a.getLength()>0?a:d.getElementsByTagName(name);
    }
    static String first(Document d,String name,String fallback) {
        NodeList a=nodes(d,name);
        return a.getLength()==0?fallback:a.item(0).getTextContent().trim();
    }
    static JSONObject parse(InputStream source)throws Exception {
        byte[] zipped=read(source,MAX_FILE);
        Map<String,byte[]> entries=new HashMap<>();
        int total=0,count=0;
        try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(zipped))) {
            ZipEntry e;
            while((e=z.getNextEntry())!=null) {
                if(++count>4000)throw new IOException("Too many EPUB entries");
                if(e.isDirectory())continue;
                String name=e.getName();
                if(name.startsWith("/")||name.contains("\\")||Arrays.asList(name.split("/")).contains(".."))throw new IOException("Invalid EPUB path");
                byte[] b=read(z,Math.min(MAX_ENTRY,MAX_UNPACKED-total));
                total+=b.length;
                entries.put(name,b);
            }
        }
        if(entries.containsKey("META-INF/encryption.xml"))throw new IOException("Encrypted/obfuscated EPUBs are not supported");
        Document container=xml(entries.get("META-INF/container.xml"));
        NodeList roots=nodes(container,"rootfile");
        if(roots.getLength()==0)throw new IOException("No EPUB package");
        String opf=((Element)roots.item(0)).getAttribute("full-path");
        Document pkg=xml(entries.get(opf));
        String base=opf.contains("/")?opf.substring(0,opf.lastIndexOf('/')):"";
        String title=Store.clip(first(pkg,"title","Untitled book"),180),author=Store.clip(first(pkg,"creator","Unknown author"),180);
        Map<String,String> manifest=new HashMap<>();
        NodeList items=nodes(pkg,"item");
        for(int i=0;i<items.getLength();i++) {
            Element x=(Element)items.item(i);
            String type=x.getAttribute("media-type");
            if(type.equals("application/xhtml+xml")||type.equals("text/html")) {
                String path=DailyMath.chapterPath(base,x.getAttribute("href"));
                if(!path.isEmpty())manifest.put(x.getAttribute("id"),path);
            }
        }
        JSONArray chapters=new JSONArray();
        NodeList spine=nodes(pkg,"itemref");
        int chars=0;
        for(int i=0;i<spine.getLength();i++) {
            if(chapters.length()>=600)throw new IOException("Too many chapters");
            String path=manifest.get(((Element)spine.item(i)).getAttribute("idref"));
            byte[] b=entries.get(path);
            if(b==null)continue;
            String html=new String(b,StandardCharsets.UTF_8);
            html=html.replaceAll("(?is)<(script|style|head|svg|iframe|object)\\b[^>]*>.*?</\\1\\s*>","").replaceAll("(?is)<img\\b[^>]*>","");
            String text=Html.fromHtml(html,Html.FROM_HTML_MODE_LEGACY).toString().trim();
            if(text.isEmpty())continue;
            chars+=text.length();
            if(chars>3_000_000)throw new IOException("Book text exceeds 3 million characters");
            chapters.put(Store.obj("title","Section "+(chapters.length()+1),"text",text));
        }
        if(chapters.length()==0)throw new IOException("No readable text chapters were found");
        return Store.obj("title",title,"author",author,"chapters",chapters);
    }
}
