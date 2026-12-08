package org.arete.discipline;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Finds usable windows with half-open busy intervals on the device's time line. */
final class TimePlanning {
    static final int DEFAULT_MINUTES = 25;

    static final class Block {
        final Instant start;
        final Instant end;

        Block(Instant start, Instant end) {
            this.start = start;
            this.end = end;
        }
    }

    static final class Slot {
        final LocalDate day;
        final LocalTime start;
        final LocalTime end;

        Slot(LocalDate day, LocalTime start, LocalTime end) {
            this.day = day;
            this.start = start;
            this.end = end;
        }

        long minutes(ZoneId zone) {
            return Duration.between(begin(zone), finish(zone)).toMinutes();
        }

        Instant begin(ZoneId zone) {return day.atTime(start).atZone(zone).toInstant();}
        Instant finish(ZoneId zone) {return day.atTime(end).atZone(zone).toInstant();}
    }

    private TimePlanning() {}

    static Slot find(LocalDate date, LocalTime open, LocalTime close, ZoneId zone,
                     Instant earliest, int minimumMinutes, int maximumMinutes, List<Block> busy) {
        if(minimumMinutes<=0||maximumMinutes<minimumMinutes||!close.isAfter(open))return null;
        Instant start=date.atTime(open).atZone(zone).toInstant();
        Instant end=date.atTime(close).atZone(zone).toInstant();
        Instant candidate=ceilMinute(start.isAfter(earliest)?start:earliest);
        List<Block> ordered=new ArrayList<>(busy);
        ordered.sort(Comparator.comparing(block->block.start));
        for(Block conflict:ordered) {
            if(!conflict.end.isAfter(candidate)||!conflict.end.isAfter(conflict.start))continue;
            if(!conflict.start.isBefore(end))break;
            if(conflict.start.isAfter(candidate)) {
                Slot found=within(date,candidate,conflict.start,zone,minimumMinutes,maximumMinutes);
                if(found!=null)return found;
            }
            candidate=ceilMinute(conflict.end);
        }
        return within(date,candidate,end,zone,minimumMinutes,maximumMinutes);
    }

    static Slot at(LocalDate day, LocalTime start, int minutes, ZoneId zone, Instant earliest, List<Block> busy) {
        LocalDateTime local=day.atTime(start);
        Instant begin=local.atZone(zone).toInstant();
        if(begin.isBefore(earliest)||!begin.atZone(zone).toLocalDateTime().equals(local))return null;
        Slot slot=within(day,begin,begin.plus(minutes,ChronoUnit.MINUTES),zone,minutes,minutes);
        return slot!=null&&available(slot,zone,earliest,busy)?slot:null;
    }

    static boolean available(Slot slot, ZoneId zone, Instant earliest, List<Block> busy) {
        Instant start=slot.begin(zone),end=slot.finish(zone);
        if(start.isBefore(earliest)||!end.isAfter(start))return false;
        for(Block block:busy)if(block.end.isAfter(block.start)&&start.isBefore(block.end)&&end.isAfter(block.start))return false;
        return true;
    }

    private static Slot within(LocalDate date, Instant start, Instant boundary, ZoneId zone,
                               int minimumMinutes, int maximumMinutes) {
        Instant end=start.plus(maximumMinutes,ChronoUnit.MINUTES);
        if(end.isAfter(boundary))end=boundary.truncatedTo(ChronoUnit.MINUTES);
        if(Duration.between(start,end).toMinutes()<minimumMinutes)return null;
        ZonedDateTime localStart=start.atZone(zone),localEnd=end.atZone(zone);
        if(!localStart.toLocalDate().equals(date)||!localEnd.toLocalDate().equals(date)
            ||!localEnd.toLocalTime().isAfter(localStart.toLocalTime())
            ||!localStart.toLocalDateTime().atZone(zone).toInstant().equals(start)
            ||!localEnd.toLocalDateTime().atZone(zone).toInstant().equals(end))return null;
        return new Slot(date,localStart.toLocalTime(),localEnd.toLocalTime());
    }

    private static Instant ceilMinute(Instant instant) {
        Instant minute=instant.truncatedTo(ChronoUnit.MINUTES);
        return minute.equals(instant)?minute:minute.plus(1,ChronoUnit.MINUTES);
    }
}
