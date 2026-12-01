package com.example.floodmonitor.grpc;

import com.example.floodmonitor.model.Location;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.google.protobuf.Timestamp;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public class FloodMonitorMapper {

    public static Timestamp toProto(LocalDateTime ldt) {
        if (ldt == null) {
            return Timestamp.getDefaultInstance();
        }
        //Hier wird LocalDateTime in Sekunden und Nanosekunden umgewandelt
        Instant instant = ldt.atZone(ZoneId.systemDefault()).toInstant();
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }
    //Hier wird der Protobuf Timestamp in LocalDateTime für Java übersetzt
    public static LocalDateTime toDomain(Timestamp ts) {
        if (ts == null || (ts.getSeconds() == 0 && ts.getNanos() == 0)) {
            return null;
        }
        Instant instant = Instant.ofEpochSecond(ts.getSeconds(), ts.getNanos());
        return LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
    }
    //Hier wird WarningLevel in gRPC WarningLevel umgewandelt
    public static com.example.floodmonitor.grpc.WarningLevel toProto(com.example.floodmonitor.model.WarningLevel wl) {
        if (wl == null) return com.example.floodmonitor.grpc.WarningLevel.WARNING_LEVEL_UNSPECIFIED;
        switch (wl) {
            case NORMAL: return com.example.floodmonitor.grpc.WarningLevel.WARNING_LEVEL_NORMAL;
            case WARNING: return com.example.floodmonitor.grpc.WarningLevel.WARNING_LEVEL_WARNING;
            case CRITICAL: return com.example.floodmonitor.grpc.WarningLevel.WARNING_LEVEL_CRITICAL;
            case UNKNOWN: return com.example.floodmonitor.grpc.WarningLevel.WARNING_LEVEL_UNKNOWN;
            default: return com.example.floodmonitor.grpc.WarningLevel.WARNING_LEVEL_UNSPECIFIED;
        }
    }
    //Umgekehrt wandelt gRPC WarningLevel in WarningLevel um
    public static com.example.floodmonitor.model.WarningLevel toDomain(com.example.floodmonitor.grpc.WarningLevel wl) {
        if (wl == null) return null;
        switch (wl) {
            case WARNING_LEVEL_NORMAL: return com.example.floodmonitor.model.WarningLevel.NORMAL;
            case WARNING_LEVEL_WARNING: return com.example.floodmonitor.model.WarningLevel.WARNING;
            case WARNING_LEVEL_CRITICAL: return com.example.floodmonitor.model.WarningLevel.CRITICAL;
            case WARNING_LEVEL_UNKNOWN: return com.example.floodmonitor.model.WarningLevel.UNKNOWN;
            default: return null;
        }
    }

    public static com.example.floodmonitor.grpc.StationStatus toProto(com.example.floodmonitor.model.StationStatus ss) {
        if (ss == null) return com.example.floodmonitor.grpc.StationStatus.STATION_STATUS_UNSPECIFIED;
        switch (ss) {
            case ONLINE: return com.example.floodmonitor.grpc.StationStatus.STATION_STATUS_ONLINE;
            case MAINTENANCE: return com.example.floodmonitor.grpc.StationStatus.STATION_STATUS_MAINTENANCE;
            case OFFLINE: return com.example.floodmonitor.grpc.StationStatus.STATION_STATUS_OFFLINE;
            default: return com.example.floodmonitor.grpc.StationStatus.STATION_STATUS_UNSPECIFIED;
        }
    }

    public static com.example.floodmonitor.model.StationStatus toDomain(com.example.floodmonitor.grpc.StationStatus ss) {
        if (ss == null) return null;
        switch (ss) {
            case STATION_STATUS_ONLINE: return com.example.floodmonitor.model.StationStatus.ONLINE;
            case STATION_STATUS_MAINTENANCE: return com.example.floodmonitor.model.StationStatus.MAINTENANCE;
            case STATION_STATUS_OFFLINE: return com.example.floodmonitor.model.StationStatus.OFFLINE;
            default: return null;
        }
    }

    public static com.example.floodmonitor.grpc.Location toProto(Location loc) {
        if (loc == null) return com.example.floodmonitor.grpc.Location.getDefaultInstance();
        return com.example.floodmonitor.grpc.Location.newBuilder()
                .setLatitude(loc.getLatitude())
                .setLongitude(loc.getLongitude())
                .build();
    }

    public static Location toDomain(com.example.floodmonitor.grpc.Location loc) {
        if (loc == null) return null;
        return new Location(loc.getLatitude(), loc.getLongitude());
    }

    public static com.example.floodmonitor.grpc.Measurement toProto(Measurement m) {
        if (m == null) return com.example.floodmonitor.grpc.Measurement.getDefaultInstance();
        return com.example.floodmonitor.grpc.Measurement.newBuilder()
                .setStationId(m.getStationId())
                .setTimestamp(toProto(m.getTimestamp()))
                .setWaterLevel(m.getWaterLevel())
                .setFlowRate(m.getFlowRate())
                .setRainfall(m.getRainfall())
                .setTemperature(m.getTemperature())
                .setBatteryLevel(m.getBatteryLevel())
                .setStatus(toProto(m.getStatus()))
                .setWarningLevel(toProto(m.getWarningLevel()))
                .build();
    }

    public static com.example.floodmonitor.grpc.Station toProto(Station s) {
        if (s == null) return com.example.floodmonitor.grpc.Station.getDefaultInstance();
        return com.example.floodmonitor.grpc.Station.newBuilder()
                .setId(s.getId())
                .setName(s.getName())
                .setRiver(s.getRiver())
                .setLocation(toProto(s.getLocation()))
                .setNormalWaterLevel(s.getNormalWaterLevel())
                .setWarningWaterLevel(s.getWarningWaterLevel())
                .setCriticalWaterLevel(s.getCriticalWaterLevel())
                .setIsActive(s.getIsActive())
                .setTimestamp(toProto(s.getTimestamp()))
                .setWaterLevel(s.getWaterLevel())
                .setFlowRate(s.getFlowRate())
                .setRainfall(s.getRainfall())
                .setTemperature(s.getTemperature())
                .setBatteryLevel(s.getBatteryLevel())
                .setStatus(toProto(s.getStatus()))
                .setWarningLevel(toProto(s.getWarningLevel()))
                .build();
    }
}
