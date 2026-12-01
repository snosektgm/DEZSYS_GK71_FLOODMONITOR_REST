package com.example.floodmonitor.config;

import com.example.floodmonitor.grpc.FloodMonitorGrpcService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class GrpcServerRunner implements CommandLineRunner, DisposableBean {

    private final FloodMonitorGrpcService grpcService;
    private final int port;
    private Server server;

    public GrpcServerRunner(FloodMonitorGrpcService grpcService, @Value("${grpc.server.port:9090}") int port) {
        this.grpcService = grpcService;
        this.port = port;
    }

    @Override
    public void run(String... args) throws Exception {
        server = ServerBuilder.forPort(port).addService(grpcService).build().start();
        System.out.println(" gRPC Server erfolgreich gestartet auf Port " + port + "");
    }

    @Override
    public void destroy() throws Exception {
        if (server != null) {
            System.out.println("Beende gRPC Server");
            server.shutdown();
        }
    }
}
