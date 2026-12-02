package org.arete.discipline;
import java.time.*;
import java.util.*;
import java.nio.*;

public final class CoreChecks {
    static int count=0;
    static void check(boolean value,String name){if(!value)throw new AssertionError(name);count++;System.out.println("PASS "+name);}
    static byte[] triangle(){ByteBuffer b=ByteBuffer.allocate(134).order(ByteOrder.LITTLE_ENDIAN);b.putInt(80,1);b.putFloat(84+12+12,2);b.putFloat(84+12+24+4,2);return b.array();}
    public static void main(String[] args)throws Exception{
        LocalDate today=LocalDate.of(2026,12,2);
        check(DailyMath.active("2026-12-01","",today),"active habit");
        check(!DailyMath.active("2026-12-03","",today),"future habit excluded");
        check(!DailyMath.active("2026-11-01","2026-12-02",today),"archived habit excluded");
        check(DailyMath.percent(3,4)==75&&DailyMath.percent(2,0)==0,"progress calculation and empty denominator");
        check(DailyMath.streak(new HashSet<>(Arrays.asList("2026-12-01","2026-11-30")),today,"2026-11-01","")==2,"streak not broken before today's check-in");
        check(DailyMath.streak(new HashSet<>(Arrays.asList("2026-12-02","2026-12-01","2026-11-29")),today,"2026-11-01","")==2,"streak stops at missed day");
        check(DailyMath.secondsRemaining(2501,1000)==2&&DailyMath.secondsRemaining(1000,2000)==0,"focus countdown rounding");
        check(DailyMath.validDate("2024-02-29")&&!DailyMath.validDate("2026-02-29")&&DailyMath.validTime("23:59")&&!DailyMath.validTime("24:00"),"date/time validation");
        check(DailyMath.chapterPath("OPS","Text/Chapter%201.xhtml#anchor").equals("OPS/Text/Chapter 1.xhtml"),"EPUB relative URI");
        check(DailyMath.chapterPath("OPS","../../secrets").isEmpty()&&DailyMath.chapterPath("OPS","https://example.org/a").isEmpty(),"EPUB traversal/external path rejected");
        MeshData m=MeshData.fromSTL(triangle());check(m.count==3&&m.imported&&m.vertices.remaining()==18,"native STL geometry and buffer");
        check(MeshData.portico().count>1000,"original 3D portico geometry");
        byte[] truncated=Arrays.copyOf(triangle(),133);boolean reject=false;try{MeshData.validate(truncated);}catch(Exception e){reject=true;}check(reject,"truncated STL rejected");
        byte[] invalid=triangle();ByteBuffer.wrap(invalid).order(ByteOrder.LITTLE_ENDIAN).putFloat(96,Float.NaN);reject=false;try{MeshData.validate(invalid);}catch(Exception e){reject=true;}check(reject,"non-finite STL rejected");
        System.out.println(count+" host logic checks passed");
    }
}
