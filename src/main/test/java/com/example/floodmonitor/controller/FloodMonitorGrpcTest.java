package com.example.floodmonitor;

import com.example.floodmonitor.grpc.*;
import com.example.floodmonitor.model.Location;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.repository.FloodMonitorRepository;
import com.example.floodmonitor.service.SimulationService;
import com.google.protobuf.Timestamp;
import io.grpc.*;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class FloodMonitorGrpcTest {

    private Server inProcessServer;
    private ManagedChannel channel;
    private FloodMonitorServiceGrpc.FloodMonitorServiceBlockingStub blockingStub;
    private FloodMonitorServiceGrpc.FloodMonitorServiceStub asyncStub;

    private FloodMonitorRepository repository;
    private SimulationService simulationService;
    private FloodMonitorGrpcService grpcService;

    @BeforeEach
    public void setUp() throws IOException {
        String serverName = InProcessServerBuilder.generateName();

        repository = new FloodMonitorRepository();
        simulationService = new SimulationService(repository, 10000);
        grpcService = new FloodMonitorGrpcService(repository, simulationService);

        inProcessServer = InProcessServerBuilder.forName(serverName)
                .directExecutor()
                .addService(grpcService)
                .build()
                .start();

        channel = InProcessChannelBuilder.forName(serverName)
                .directExecutor()
                .build();

        blockingStub = FloodMonitorServiceGrpc.newBlockingStub(channel);
        asyncStub = FloodMonitorServiceGrpc.newStub(channel);
    }

    @AfterEach
    public void tearDown() {
        simulationService.stopSimulation();
        channel.shutdownNow();
        inProcessServer.shutdownNow();
    }

    @Test
    public void test01_retrieveAllStations() {
        ListStationsResponse response = blockingStub.listStations(ListStationsRequest.getDefaultInstance());
        assertEquals(4, response.getStationsCount());
    }

    @Test
    public void test02_retrieveExistingStation() {
        com.example.floodmonitor.grpc.Station station = blockingStub.getStation(
                GetStationRequest.newBuilder().setStationId("1").build()
        );
        assertNotNull(station);
        assertEquals("1", station.getId());
        assertEquals("Wien Donauinsel", station.getName());
    }

    @Test
    public void test03_requestUnknownStationReceivesNotFound() {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () -> {
            blockingStub.getStation(GetStationRequest.newBuilder().setStationId("9999").build());
        });
        assertEquals(Status.Code.NOT_FOUND, ex.getStatus().getCode());
    }

    @Test
    public void test04_retrieveLatestMeasurement() {
        simulationService.simulationSchritt();
        com.example.floodmonitor.grpc.Measurement latest = blockingStub.getLatestMeasurement(
                GetLatestMeasurementRequest.newBuilder().setStationId("1").build()
        );
        assertNotNull(latest);
        assertEquals("1", latest.getStationId());
    }

    @Test
    public void test05_filterMeasurementsByTimePeriod() {
        LocalDateTime t1 = LocalDateTime.now().minusHours(2);
        LocalDateTime t2 = LocalDateTime.now().minusHours(1);

        repository.messungSpeichern(new com.example.floodmonitor.model.Measurement(
                "1", t1, 200.0, 440.0, 0.0, 10.0, 100,
                com.example.floodmonitor.model.StationStatus.ONLINE,
                com.example.floodmonitor.model.WarningLevel.NORMAL
        ));
        repository.messungSpeichern(new com.example.floodmonitor.model.Measurement(
                "1", t2, 210.0, 460.0, 0.0, 10.0, 100,
                com.example.floodmonitor.model.StationStatus.ONLINE,
                com.example.floodmonitor.model.WarningLevel.NORMAL
        ));

        Timestamp from = FloodMonitorMapper.toProto(t1.minusMinutes(10));
        Timestamp to = FloodMonitorMapper.toProto(t1.plusMinutes(10));

        ListMeasurementsResponse response = blockingStub.listMeasurements(
                ListMeasurementsRequest.newBuilder().setStationId("1").setFrom(from).setTo(to).build()
        );

        assertEquals(1, response.getMeasurementsCount());
        assertEquals(200.0, response.getMeasurements(0).getWaterLevel(), 0.01);
    }

    @Test
    public void test06_rejectPeriodWhereFromIsAfterTo() {
        LocalDateTime now = LocalDateTime.now();
        Timestamp from = FloodMonitorMapper.toProto(now);
        Timestamp to = FloodMonitorMapper.toProto(now.minusHours(1));

        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () -> {
            blockingStub.listMeasurements(
                    ListMeasurementsRequest.newBuilder().setStationId("1").setFrom(from).setTo(to).build()
            );
        });
        assertEquals(Status.Code.INVALID_ARGUMENT, ex.getStatus().getCode());
    }

    @Test
    public void test07_distinguishOmittedIsActiveFilterFromFalse() {
        ListStationsResponse all = blockingStub.listStations(ListStationsRequest.getDefaultInstance());
        assertEquals(4, all.getStationsCount());

        ListStationsResponse inactiveOnly = blockingStub.listStations(
                ListStationsRequest.newBuilder().setIsActive(false).build()
        );
        assertEquals(1, inactiveOnly.getStationsCount());
        assertEquals("4", inactiveOnly.getStations(0).getId());

        ListStationsResponse activeOnly = blockingStub.listStations(
                ListStationsRequest.newBuilder().setIsActive(true).build()
        );
        assertEquals(3, activeOnly.getStationsCount());
    }

    @Test
    public void test08_calculateWarningLevelBoundaries() {
        Station s = new Station("test", "Test Station", "Donau",
                new Location(0, 0), 200.0, 300.0, 400.0, true);

        s.setWaterLevel(299.9);
        assertEquals(com.example.floodmonitor.model.WarningLevel.NORMAL, simulationService.calculateWarninglevel(s));

        s.setWaterLevel(300.0);
        assertEquals(com.example.floodmonitor.model.WarningLevel.WARNING, simulationService.calculateWarninglevel(s));

        s.setWaterLevel(350.0);
        assertEquals(com.example.floodmonitor.model.WarningLevel.WARNING, simulationService.calculateWarninglevel(s));

        s.setWaterLevel(400.0);
        assertEquals(com.example.floodmonitor.model.WarningLevel.CRITICAL, simulationService.calculateWarninglevel(s));

        s.setWaterLevel(450.0);
        assertEquals(com.example.floodmonitor.model.WarningLevel.CRITICAL, simulationService.calculateWarninglevel(s));

        s.setIsActive(false);
        assertEquals(com.example.floodmonitor.model.WarningLevel.UNKNOWN, simulationService.calculateWarninglevel(s));
    }

    @Test
    public void test09_defaultLimitAndRejectInvalidLimits() {
        StatusRuntimeException exLow = assertThrows(StatusRuntimeException.class, () -> {
            blockingStub.listMeasurements(
                    ListMeasurementsRequest.newBuilder().setStationId("1").setLimit(0).build()
            );
        });
        assertEquals(Status.Code.INVALID_ARGUMENT, exLow.getStatus().getCode());

        StatusRuntimeException exHigh = assertThrows(StatusRuntimeException.class, () -> {
            blockingStub.listMeasurements(
                    ListMeasurementsRequest.newBuilder().setStationId("1").setLimit(1001).build()
            );
        });
        assertEquals(Status.Code.INVALID_ARGUMENT, exHigh.getStatus().getCode());

        ListMeasurementsResponse resp = blockingStub.listMeasurements(
                ListMeasurementsRequest.newBuilder().setStationId("1").build()
        );
        assertNotNull(resp);
    }

    @Test
    public void test10_emptyListWhenNoMeasurementsMatch() {
        ListMeasurementsResponse resp = blockingStub.listMeasurements(
                ListMeasurementsRequest.newBuilder().setStationId("4").build()
        );
        assertEquals(0, resp.getMeasurementsCount());
    }

    @Test
    public void test11_deliverMultipleNewMeasurementsThroughSubscription() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(3);
        List<com.example.floodmonitor.grpc.Measurement> received = new ArrayList<>();

        asyncStub.subscribeMeasurements(
                SubscribeMeasurementsRequest.newBuilder().setStationId("1").build(),
                new StreamObserver<>() {
                    @Override
                    public void onNext(com.example.floodmonitor.grpc.Measurement value) {
                        received.add(value);
                        latch.countDown();
                    }
                    @Override
                    public void onError(Throwable t) {}
                    @Override
                    public void onCompleted() {}
                }
        );

        simulationService.simulationSchritt();
        simulationService.simulationSchritt();
        simulationService.simulationSchritt();

        boolean ok = latch.await(2, TimeUnit.SECONDS);
        assertTrue(ok);
        assertEquals(3, received.size());
    }

    @Test
    public void test12_excludeMeasurementsFromOtherStationsOrWarningLevels() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        List<com.example.floodmonitor.grpc.Measurement> received = new ArrayList<>();

        asyncStub.subscribeMeasurements(
                SubscribeMeasurementsRequest.newBuilder().setStationId("2").build(),
                new StreamObserver<>() {
                    @Override
                    public void onNext(com.example.floodmonitor.grpc.Measurement value) {
                        received.add(value);
                        latch.countDown();
                    }
                    @Override
                    public void onError(Throwable t) {}
                    @Override
                    public void onCompleted() {}
                }
        );

        simulationService.simulationSchritt();

        assertTrue(latch.await(2, TimeUnit.SECONDS));
        for (com.example.floodmonitor.grpc.Measurement m : received) {
            assertEquals("2", m.getStationId());
        }
    }

    @Test
    public void test13_removeSubscriptionAfterClientCancellation() {
        ClientCall<SubscribeMeasurementsRequest, com.example.floodmonitor.grpc.Measurement> call =
                channel.newCall(FloodMonitorServiceGrpc.getSubscribeMeasurementsMethod(), CallOptions.DEFAULT);

        call.start(new ClientCall.Listener<>() {}, new Metadata());
        call.sendMessage(SubscribeMeasurementsRequest.newBuilder().setStationId("1").build());
        call.halfClose();
        call.request(1);

        assertEquals(1, simulationService.getSubscriberCount());

        call.cancel("Client cancelled test", null);
        assertEquals(0, simulationService.getSubscriberCount());
    }

    @Test
    public void test14_observeDeadlineExceededForDelayedRequest() {
        FloodMonitorServiceGrpc.FloodMonitorServiceBlockingStub stubWithShortDeadline =
                blockingStub.withDeadlineAfter(1, TimeUnit.MILLISECONDS);

        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () -> {
            for (int i = 0; i < 100; i++) {
                stubWithShortDeadline.listStations(ListStationsRequest.getDefaultInstance());
            }
        });

        assertEquals(Status.Code.DEADLINE_EXCEEDED, ex.getStatus().getCode());
    }

    @Test
    public void test15_preserveTimestampsAndEnumsDuringMapping() {
        LocalDateTime originalLdt = LocalDateTime.of(2026, 11, 24, 15, 30, 45, 123456000);
        Timestamp protoTimestamp = FloodMonitorMapper.toProto(originalLdt);
        LocalDateTime convertedLdt = FloodMonitorMapper.toDomain(protoTimestamp);

        assertEquals(originalLdt, convertedLdt);

        for (com.example.floodmonitor.model.WarningLevel wl : com.example.floodmonitor.model.WarningLevel.values()) {
            com.example.floodmonitor.grpc.WarningLevel protoWl = FloodMonitorMapper.toProto(wl);
            com.example.floodmonitor.model.WarningLevel backWl = FloodMonitorMapper.toDomain(protoWl);
            assertEquals(wl, backWl);
        }
    }
}
