package com.example.floodmonitor.grpc;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.repository.FloodMonitorRepository;
import com.example.floodmonitor.service.SimulationService;
import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
//Erbt von der Klasse die .proto Datei automatisch erstellt hat
public class FloodMonitorGrpcService extends FloodMonitorServiceGrpc.FloodMonitorServiceImplBase {

    private final FloodMonitorRepository repository;
    private final SimulationService simulationService;

    public FloodMonitorGrpcService(FloodMonitorRepository repository, SimulationService simulationService) {
        this.repository = repository;
        this.simulationService = simulationService;
    }

    //Listet Stationen mit optionalen Filtern auf 
    @Override
    public void listStations(ListStationsRequest request, StreamObserver<ListStationsResponse> responseObserver) {
        String river = null;
        if (request.hasRiver()) {
            river = request.getRiver();
        }

        Boolean isActive = null;
        if (request.hasIsActive()) {
            isActive = request.getIsActive();
        }

        com.example.floodmonitor.model.WarningLevel warningLevel = null;
        if (request.hasWarningLevel()) {
            if (isInvalidWarningLevel(request.getWarningLevel(), responseObserver)) {
                return;
            }
            warningLevel = FloodMonitorMapper.toDomain(request.getWarningLevel());
        }

        List<Station> stations = simulationService.getfilterStationen(river, isActive, warningLevel);

        ListStationsResponse.Builder responseBuilder = ListStationsResponse.newBuilder();
        for (Station s : stations) {
            responseBuilder.addStations(FloodMonitorMapper.toProto(s));
        }

        responseObserver.onNext(responseBuilder.build());
        responseObserver.onCompleted();
    }

    //Liefert genau eine Station anhand der ID
    @Override
    public void getStation(GetStationRequest request, StreamObserver<com.example.floodmonitor.grpc.Station> responseObserver) {
        String id = request.getStationId();
        if (isMissingStationId(id, responseObserver)) {
            return;
        }

        Station station = repository.findeStationMitId(id);
        if (station == null) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("Station mit ID " + id + " wurde nicht gefunden")
                    .asRuntimeException());
            return;
        }

        responseObserver.onNext(FloodMonitorMapper.toProto(station));
        responseObserver.onCompleted();
    }

    //Liefert die aktuelle Messung einer Station
    @Override
    public void getLatestMeasurement(GetLatestMeasurementRequest request, StreamObserver<com.example.floodmonitor.grpc.Measurement> responseObserver) {
        String id = request.getStationId();
        if (isMissingStationId(id, responseObserver)) {
            return;
        }

        Station station = repository.findeStationMitId(id);
        if (station == null) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("Station mit ID " + id + " existiert nicht")
                    .asRuntimeException());
            return;
        }

        Measurement latest = repository.neuesteMessungVonStation(id);
        if (latest == null) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("Keine Messung für Station " + id + " vorhanden")
                    .asRuntimeException());
            return;
        }

        responseObserver.onNext(FloodMonitorMapper.toProto(latest));
        responseObserver.onCompleted();
    }

    //Liefert Messungen mit optionalen Filtern auf
    @Override
    public void listMeasurements(ListMeasurementsRequest request, StreamObserver<ListMeasurementsResponse> responseObserver) {
        String id = request.getStationId();
        if (isMissingStationId(id, responseObserver)) {
             return;
        }

        if (repository.findeStationMitId(id) == null) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("Station mit ID " + id + " nicht gefunden")
                    .asRuntimeException());
            return;
        }

        com.example.floodmonitor.model.WarningLevel warningLevel = null;
        if (request.hasWarningLevel()) {
            if (isInvalidWarningLevel(request.getWarningLevel(), responseObserver)) {
                return;
            }
            warningLevel = FloodMonitorMapper.toDomain(request.getWarningLevel());
        }

        int limit = 100;
        if (request.hasLimit()) {
            limit = request.getLimit();
            if (limit < 1 || limit > 1000) {
                responseObserver.onError(Status.INVALID_ARGUMENT
                        .withDescription("Limit muss zwischen 1 und 1000 liegen")
                        .asRuntimeException());
                return;
            }
        }

        LocalDateTime from = null;
        if (request.hasFrom()) {
            from = FloodMonitorMapper.toDomain(request.getFrom());
        }

        LocalDateTime to = null;
        if (request.hasTo()) {
            to = FloodMonitorMapper.toDomain(request.getTo());
        }

        if (from != null && to != null && from.isAfter(to)) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Der 'from'-Zeitstempel muss vor oder gleich 'to' sein")
                    .asRuntimeException());
            return;
        }

        List<Measurement> messungen = simulationService.getMeasurements(id, from, to, warningLevel, limit);

        ListMeasurementsResponse.Builder responseBuilder = ListMeasurementsResponse.newBuilder();
        for (Measurement m : messungen) {
            responseBuilder.addMeasurements(FloodMonitorMapper.toProto(m));
        }

        responseObserver.onNext(responseBuilder.build());
        responseObserver.onCompleted();
    }

    //Liefert aktuelle Warnungen aus 
    @Override
    public void listAlerts(ListAlertsRequest request, StreamObserver<ListAlertsResponse> responseObserver) {
        String river = null;
        if (request.hasRiver()) {
            river = request.getRiver();
        }

        com.example.floodmonitor.model.WarningLevel warningLevel = null;
        if (request.hasWarningLevel()) {
            if (isInvalidWarningLevel(request.getWarningLevel(), responseObserver)) {
                return;
            }
            warningLevel = FloodMonitorMapper.toDomain(request.getWarningLevel());
        }

        List<Measurement> alerts = simulationService.getAlerts(warningLevel, river);

        ListAlertsResponse.Builder responseBuilder = ListAlertsResponse.newBuilder();
        for (Measurement m : alerts) {
            responseBuilder.addAlerts(FloodMonitorMapper.toProto(m));
        }

        responseObserver.onNext(responseBuilder.build());
        responseObserver.onCompleted();
    }

    //Abonniert laufende Messwerte
    @Override
    public void subscribeMeasurements(SubscribeMeasurementsRequest request, StreamObserver<com.example.floodmonitor.grpc.Measurement> responseObserver) {
        String stationId = request.getStationId();
        if (isMissingStationId(stationId, responseObserver)) {
            return;
        }

        if (repository.findeStationMitId(stationId) == null) {
            responseObserver.onError(Status.NOT_FOUND
                    .withDescription("Station mit ID " + stationId + " existiert nicht")
                    .asRuntimeException());
            return;
        }

        com.example.floodmonitor.model.WarningLevel warningLevel = null;
        if (request.hasWarningLevel()) {
            if (isInvalidWarningLevel(request.getWarningLevel(), responseObserver)) {
                return;
            }
            warningLevel = FloodMonitorMapper.toDomain(request.getWarningLevel());
        }

        //Ermitteln ob der Abonnent erreichbar ist
        ServerCallStreamObserver<com.example.floodmonitor.grpc.Measurement> serverObserver = null;
        if (responseObserver instanceof ServerCallStreamObserver) {
            serverObserver = (ServerCallStreamObserver<com.example.floodmonitor.grpc.Measurement>) responseObserver;
        }

        //Abonnenten anlegen
        SimulationService.StreamSubscriber subscriber = new SimulationService.StreamSubscriber(
                stationId, warningLevel, responseObserver, serverObserver
        );

        simulationService.addSubscriber(subscriber);

        //Beim Abbruch wird der Abonnent entfernt
        if (serverObserver != null) {
            serverObserver.setOnCancelHandler(() -> {
                simulationService.removeSubscriber(subscriber);
            });
        }
    }

    //prüft ob die Station null oder leer ist
    private boolean isMissingStationId(String id, StreamObserver<?> responseObserver) {
        if (id == null || id.trim().isEmpty()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Station ID darf nicht leer sein")
                    .asRuntimeException());
            return true;
        }
        return false;
    }

    //prüft ob der Warninglevel unbekannt ist
    private boolean isInvalidWarningLevel(WarningLevel level, StreamObserver<?> responseObserver) {
        if (level == WarningLevel.WARNING_LEVEL_UNSPECIFIED || level == WarningLevel.UNRECOGNIZED) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Expliziter Wert UNSPECIFIED oder unbekannter Enum-Wert ist ungültig")
                    .asRuntimeException());
            return true;
        }
        return false;
    }
}