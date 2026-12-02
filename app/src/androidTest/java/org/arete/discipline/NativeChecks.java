package org.arete.discipline;
import android.app.*;
import android.os.Bundle;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.*;
/** Run on an isolated emulator only. Tests Android JSON, persistence, reminders and text EPUB parsing. */
public final class NativeChecks extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }
    void check(boolean v,String message) {
        if(!v)throw new AssertionError(message);
    }
    void entry(ZipOutputStream z,String name,String text)throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }
    @Override public void onStart() {
        Bundle results=new Bundle();
        try {
            Instant sameInstant=Instant.parse("2026-12-03T02:00:00Z");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("Africa/Dar_es_Salaam")))==DayTheme.MORNING,"morning from local zone");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("UTC")))==DayTheme.NIGHT,"night at the same instant");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("Asia/Tokyo")).plusHours(1))==DayTheme.DAY,"day starts at noon");
            check(DayTheme.at(sameInstant.atZone(ZoneId.of("Asia/Tokyo")).plusHours(6))==DayTheme.EVENING,"evening begins at 17:00");
            Store store=new Store(getTargetContext());
            store.data=Store.fresh();
            store.save();
            check(store.stats(LocalDate.now())[1]==4,"initial habits");
            store.toggle("reading",Store.today());
            Store again=new Store(getTargetContext());
            check(again.done("reading",Store.today()),"persistent habit");
            check(again.stats(LocalDate.now())[0]==1,"daily count");
            JSONObject h=again.find("habits","reading");
            Store.put(h,"time","23:55");
            again.save();
            check(ReminderScheduler.read(getTargetContext()).length()>0,"reminder serialized");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(ZipOutputStream z=new ZipOutputStream(bytes)) {
                entry(z,"META-INF/container.xml","<container xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
                entry(z,"OPS/book.opf","<package xmlns='http://www.idpf.org/2007/opf'><metadata xmlns:dc='http://purl.org/dc/elements/1.1/'><dc:title>Test Book</dc:title><dc:creator>Test Author</dc:creator></metadata><manifest><item id='x' href='one.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='x'/></spine></package>");
                entry(z,"OPS/one.xhtml","<html><head><title>Hidden title</title></head><body><p>Practice virtue.</p><script>NOT READER TEXT</script></body></html>");
            }
            JSONObject book=EpubBook.parse(new ByteArrayInputStream(bytes.toByteArray()));
            check(book.optString("title").equals("Test Book"),"EPUB metadata");
            String text=book.getJSONArray("chapters").getJSONObject(0).optString("text");
            check(text.contains("Practice virtue.")&&!text.contains("NOT READER TEXT"),"safe native EPUB text");
            JSONObject backup=new JSONObject(again.data.toString());
            Store.put(backup,"philosopher","confucius");
            Store.put(backup,"batterySaver",true);
            TodayBoard board=new TodayBoard(backup);
            check(board.visible(TodayBoard.Tile.REFLECTION),"older layouts show reflection");
            board.move(TodayBoard.Tile.RHYTHM,-1);
            board.setVisible(TodayBoard.Tile.REFLECTION,false);
            board.write(backup);
            Set<String> guides=new HashSet<>(Arrays.asList("marcus","confucius"));
            again.restore(backup,guides);
            Store restored=new Store(getTargetContext());
            check("confucius".equals(restored.data.optString("philosopher")),"expanded guide restored");
            check(restored.data.optBoolean("batterySaver"),"battery preference restored");
            TodayBoard layout=new TodayBoard(restored.data);
            check(layout.order.get(1)==TodayBoard.Tile.RHYTHM,"widget order restored");
            check(!layout.visible(TodayBoard.Tile.REFLECTION),"widget visibility restored");
            check(layout.order.size()==TodayBoard.Tile.values().length,"each widget appears once");
            Store.put(backup,"philosopher","unknown");
            again.restore(backup,guides);
            check("marcus".equals(again.data.optString("philosopher")),"unknown guide falls back");
            again.data=Store.fresh();
            again.save();
            results.putString("stream","\nARETE_NATIVE_CHECKS: PASS\n");
            finish(Activity.RESULT_OK,results);
        }
        catch(Throwable error) {
            results.putString("stream","\nARETE_NATIVE_CHECKS: FAIL: "+error+"\n");
            finish(Activity.RESULT_CANCELED,results);
        }
    }
}
