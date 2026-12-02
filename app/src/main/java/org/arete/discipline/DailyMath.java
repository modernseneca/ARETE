package org.arete.discipline;
import java.time.*;
import java.util.*;
final class DailyMath {
    static boolean active(String start,String end,LocalDate d) {
        return start.compareTo(d.toString())<=0&&(end.isEmpty()||end.compareTo(d.toString())>0);
    }
    static int percent(int done,int total) {
        return total<=0?0:Math.max(0,Math.min(100,Math.round(100f*done/total)));
    }
    static int streak(Set<String> dates,LocalDate today,String start,String end) {
        int count=0;
        LocalDate d=dates.contains(today.toString())?today:today.minusDays(1);
        while(count<3660&&active(start,end,d)&&dates.contains(d.toString())) {
            count++;
            d=d.minusDays(1);
        }
        return count;
    }
    static long secondsRemaining(long end,long now) {
        return Math.max(0,(end-now+999)/1000);
    }
    static boolean validDate(String s) {
        try {
            return LocalDate.parse(s).toString().equals(s);
        }
        catch(Exception e) {
            return false;
        }
    }
    static boolean validTime(String s) {
        return s!=null&&s.matches("(?:[01]\\d|2[0-3]):[0-5]\\d");
    }
    static String chapterPath(String base,String href) {
        try {
            java.net.URI u=new java.net.URI(href);
            if(u.isAbsolute()||u.getAuthority()!=null)return "";
            String p=u.getPath();
            if(p==null||p.isEmpty()||p.startsWith("/")||p.contains("\\"))return "";
            String path=java.nio.file.Paths.get(base).resolve(p).normalize().toString().replace('\\','/');
            return path.startsWith("../")||path.equals("..")||path.startsWith("/")?"":path;
        }
        catch(Exception e) {
            return "";
        }
    }
}
