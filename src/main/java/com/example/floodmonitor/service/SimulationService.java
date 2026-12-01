package com.example.floodmonitor.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.floodmonitor.grpc.FloodMonitorMapper;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.repository.FloodMonitorRepository;

import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import jakarta.annotation.PreDestroy;

@Service
public class SimulationService {

    private final Random r = new Random();
    private final long simulationsIntervall;
    private final FloodMonitorRepository repository;

    private final List<StreamSubscriber> subscribers = new CopyOnWriteArrayList<>(); //Das ist eine Threadsichere Array Liste die bei jeder Änderung eine Kopie erstellt
    private boolean running = true;
    private final Thread simulationThread;

    public SimulationService(FloodMonitorRepository repository, @Value("${floodmonitor.simulation.interval-ms:3000}") long simulationsIntervall) {
        this.repository = repository;
        this.simulationsIntervall = simulationsIntervall;

        this.simulationThread = new Thread(this::runSimulationLoop, "Simulation Thread");
        this.simulationThread.setDaemon(true);
        this.simulationThread.start();
    }

    private void runSimulationLoop() {
        while (running) {
            try {
                Thread.sleep(simulationsIntervall);
                simulationSchritt();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }
    //Wird von Spring automatisch beim Herunterfahren aufgerufen 
    @PreDestroy
    public void stopSimulation() {
        running = false;
        if (simulationThread != null) {
            simulationThread.interrupt();
        }
        for (StreamSubscriber sub : subscribers) {
            try {
                sub.getObserver().onCompleted();
            } catch (Exception ignored) {}
        }
        subscribers.clear();
    }

    private double runden(double wert) {
        return Math.round(wert * 10.0) / 10.0;
    }

    public synchronized void simulationSchritt() {
        LocalDateTime now = LocalDateTime.now();
        List<Station> stations = repository.alleStationen();

        for (Station station : stations) {
            if (!station.getIsActive() || station.getStatus() == StationStatus.OFFLINE) {
                station.setWarningLevel(WarningLevel.UNKNOWN);
                continue;
            }

            int neueBatterie = Math.max(0, station.getBatteryLevel() - r.nextInt(3));
            station.setBatteryLevel(neueBatterie);
            if (neueBatterie < 20) {
                station.setStatus(StationStatus.MAINTENANCE);
            }

            double regen = runden(r.nextDouble() * 5.0);
            station.setRainfall(regen);

            double veraenderung = (r.nextDouble() * 4.0 - 1.8) + (regen * 0.3);
            double neuerWasserstand = Math.max(0, station.getWaterLevel() + veraenderung);
            station.setWaterLevel(runden(neuerWasserstand));

            station.setFlowRate(runden(station.getWaterLevel() * 2.2));
            station.setTemperature(runden(station.getTemperature() + (r.nextDouble() - 0.5)));
            station.setTimestamp(now);
            station.setWarningLevel(calculateWarninglevel(station));

            Measurement m = new Measurement(
                    station.getId(),
                    station.getTimestamp(),
                    station.getWaterLevel(),
                    station.getFlowRate(),
                    station.getRainfall(),
                    station.getTemperature(),
                    station.getBatteryLevel(),
                    station.getStatus(),
                    station.getWarningLevel()
            );

            repository.messungSpeichern(m);
            benachrichtigeAbonnenten(m);
        }
    }

    public void simulation() {
        simulationSchritt();
    }

    public WarningLevel calculateWarninglevel(Station station) {
        if (!station.getIsActive() || station.getStatus() == StationStatus.OFFLINE) {
            return WarningLevel.UNKNOWN;
        }
        if (station.getWaterLevel() >= station.getCriticalWaterLevel()) {
            return WarningLevel.CRITICAL;
        } else if (station.getWaterLevel() >= station.getWarningWaterLevel()) {
            return WarningLevel.WARNING;
        } else {
            return WarningLevel.NORMAL;
        }
    }

    //fügt einen neuen Abonnenten hinzu
    public void addSubscriber(StreamSubscriber subscriber) {
        subscribers.add(subscriber);
    }
    //Entfernt den Abonnenten
    public void removeSubscriber(StreamSubscriber subscriber) {
        subscribers.remove(subscriber);
    }
    //gibt die aktuelle Anzahl aktiver Abonnenten zurück
    public int getSubscriberCount() {
        return subscribers.size();
    }

    //Verteilt neue Messungen an alle passenden Abonnenten
    private void benachrichtigeAbonnenten(Measurement m) {
        com.example.floodmonitor.grpc.Measurement protoMeasurement = FloodMonitorMapper.toProto(m);

        for (StreamSubscriber sub : subscribers) {
            if (!sub.getStationId().equals(m.getStationId())) {
                continue;
            }
            if (sub.getWarningLevelFilter() != null && sub.getWarningLevelFilter() != m.getWarningLevel()) {
                continue;
            }

            // Slow-Client Handling
            if (sub.getServerCallStreamObserver() != null && !sub.getServerCallStreamObserver().isReady()) {
                try {
                    sub.getObserver().onError(Status.RESOURCE_EXHAUSTED
                            .withDescription("Client ist zu langsam, Verbindung beendet")
                            .asRuntimeException());
                } catch (Exception ignored) {}
                subscribers.remove(sub);
                continue;
            }
            //synchronized, damit nicht zwei gleichzeitige Aufrufe den Observer blockieren
            synchronized (sub) {
                try {
                    sub.getObserver().onNext(protoMeasurement);
                } catch (Exception e) {
                    subscribers.remove(sub);
                }
            }
        }
    }

    public List<Station> getfilterStationen(String river, Boolean isActive, WarningLevel warnung) {
        List<Station> filterListe = new ArrayList<>();
        List<Station> stations = repository.alleStationen();

        for (Station s : stations) {
            if (river != null && !s.getRiver().equalsIgnoreCase(river)) {
                continue;
            }
            if (isActive != null && s.getIsActive() != isActive) {
                continue;
            }
            if (warnung != null && s.getWarningLevel() != warnung) {
                continue;
            }
            filterListe.add(s);
        }
        return filterListe;
    }

    public Station getStationById(String id) {
        Station station = repository.findeStationMitId(id);
        if (station == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Diese Station existiert nicht");
        }
        return station;
    }

    public Measurement getLatesMeasurement(String stationId) {
        if (repository.findeStationMitId(stationId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Diese Station existiert nicht");
        }
        Measurement neu = repository.neuesteMessungVonStation(stationId);
        if (neu == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Es gibt keine Messungen");
        }
        return neu;
    }

    public List<Measurement> getMeasurements(String stationId, LocalDateTime from, LocalDateTime to,
                                             WarningLevel warning, int limit) {
        if (repository.findeStationMitId(stationId) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Diese Station existiert nicht");
        }
        List<Measurement> messungen = repository.alleMessungenVonStation(stationId);
        List<Measurement> gefiltert = new ArrayList<>();

        for (Measurement m : messungen) {
            if (from != null && m.getTimestamp().isBefore(from)) {
                continue;
            }
            if (to != null && m.getTimestamp().isAfter(to)) {
                continue;
            }
            if (warning != null && m.getWarningLevel() != warning) {
                continue;
            }
            gefiltert.add(m);
        }

        // Aufsteigend sortieren
        gefiltert.sort(Comparator.comparing(Measurement::getTimestamp));

        if (gefiltert.size() > limit) {
            return gefiltert.subList(0, limit);
        }
        return gefiltert;
    }

    public List<Measurement> getAlerts(WarningLevel warning, String river) {
        List<Measurement> alerts = new ArrayList<>();
        List<Station> stations = repository.alleStationen();
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(60);

        for (Station s : stations) {
            Measurement neu = repository.neuesteMessungVonStation(s.getId());
            if (neu == null) {
                continue;
            }
            if (neu.getTimestamp().isBefore(cutoff)) {
                continue; // Veraltet
            }

            boolean isWarnung = (neu.getWarningLevel() == WarningLevel.WARNING);
            boolean isCritical = (neu.getWarningLevel() == WarningLevel.CRITICAL);
            if (!isWarnung && !isCritical) {
                continue;
            }
            if (warning != null && neu.getWarningLevel() != warning) {
                continue;
            }
            if (river != null && !s.getRiver().equalsIgnoreCase(river)) {
                continue;
            }
            alerts.add(neu);
        }
        return alerts;
    }

    //Klasse für einen Abonnenten mit allen Daten
    public static class StreamSubscriber {
        private final String stationId;
        private final WarningLevel warningLevelFilter;
        private final StreamObserver<com.example.floodmonitor.grpc.Measurement> observer;
        private final ServerCallStreamObserver<com.example.floodmonitor.grpc.Measurement> serverCallStreamObserver;

        public StreamSubscriber(String stationId, WarningLevel warningLevelFilter, StreamObserver<com.example.floodmonitor.grpc.Measurement> observer, ServerCallStreamObserver<com.example.floodmonitor.grpc.Measurement> serverCallStreamObserver) {
            this.stationId = stationId;
            this.warningLevelFilter = warningLevelFilter;
            this.observer = observer;
            this.serverCallStreamObserver = serverCallStreamObserver;
        }

        public String getStationId() { return stationId; }
        public WarningLevel getWarningLevelFilter() { return warningLevelFilter; }
        public StreamObserver<com.example.floodmonitor.grpc.Measurement> getObserver() { return observer; }
        public ServerCallStreamObserver<com.example.floodmonitor.grpc.Measurement> getServerCallStreamObserver() {
            return serverCallStreamObserver;
        }
    }
}