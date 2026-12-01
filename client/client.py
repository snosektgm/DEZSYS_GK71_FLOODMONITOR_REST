import sys
import argparse
from datetime import datetime
import grpc
from google.protobuf.timestamp_pb2 import Timestamp

#import die generierten Python Module
try:
    import flood_monitor_pb2 as pb2
    import flood_monitor_pb2_grpc as pb2_grpc
except ImportError:
    print("Hinweis: Bitte generiere zuerst die Python-Klassen mit:")
    print("python -m grpc_tools.protoc -I../src/main/proto --python_out=. --grpc_python_out=. ../src/main/proto/flood_monitor.proto")
    pb2 = None
    pb2_grpc = None


def format_timestamp(proto_ts):
    #Wandelt eine Protobuf Timestamp in einen lesbaren String um
    if not proto_ts or (proto_ts.seconds == 0 and proto_ts.nanos == 0):
        return "N/A"
    dt = datetime.fromtimestamp(proto_ts.seconds + proto_ts.nanos / 1e9)
    return dt.strftime("%Y-%m-%d %H:%M:%S")

# Wandelt eine ISO Datumstring in einen Protobuf Timestamp um
def parse_timestamp(iso_str):
    dt = datetime.fromisoformat(iso_str)
    epoch = dt.timestamp()
    seconds = int(epoch)
    nanos = int((epoch - seconds) * 1e9)
    return Timestamp(seconds=seconds, nanos=nanos)

#Wandelt den Warning Text in Protobuf Enum um
def parse_warning_level(level_str):
    if level_str is None:
        return None
    mapping = {
        "UNSPECIFIED": pb2.WARNING_LEVEL_UNSPECIFIED,
        "NORMAL": pb2.WARNING_LEVEL_NORMAL,
        "WARNING": pb2.WARNING_LEVEL_WARNING,
        "CRITICAL": pb2.WARNING_LEVEL_CRITICAL,
        "UNKNOWN": pb2.WARNING_LEVEL_UNKNOWN,
    }
    return mapping[level_str.upper()]

#Hier werden alle Felder der Station auf der Konsole zurückgegeben
def print_station(s):
    print(f"Station ID:    {s.id}")
    print(f"Name:          {s.name}")
    print(f"Fluss:         {s.river}")
    print(f"Koordinaten:   Lat: {s.location.latitude:.4f}, Long: {s.location.longitude:.4f}")
    print(f"Wasserstand:   {s.water_level:.1f} cm (Normal: {s.normal_water_level:.1f}, Warnung: {s.warning_water_level:.1f}, Kritisch: {s.critical_water_level:.1f})")
    print(f"Durchfluss:    {s.flow_rate:.1f} m³/s")
    print(f"Niederschlag:  {s.rainfall:.1f} mm/h")
    print(f"Temperatur:    {s.temperature:.1f} °C")
    print(f"Batterie:      {s.battery_level}%")
    print(f"Status:        {pb2.StationStatus.Name(s.status)}")
    print(f"Warnstufe:     {pb2.WarningLevel.Name(s.warning_level)}")
    print(f"Aktiv:         {s.is_active}")
    print(f"Zeitstempel:   {format_timestamp(s.timestamp)}")
    print("-" * 50)

#Gibt einen einzelnen Messwert formatiert zurück
def print_measurement(m):
    print(f"Station ID:    {m.station_id}")
    print(f"Zeitstempel:   {format_timestamp(m.timestamp)}")
    print(f"Wasserstand:   {m.water_level:.1f} cm")
    print(f"Durchfluss:    {m.flow_rate:.1f} m³/s")
    print(f"Niederschlag:  {m.rainfall:.1f} mm/h")
    print(f"Temperatur:    {m.temperature:.1f} °C")
    print(f"Batterie:      {m.battery_level}%")
    print(f"Status:        {pb2.StationStatus.Name(m.status)}")
    print(f"Warnstufe:     {pb2.WarningLevel.Name(m.warning_level)}")
    print("-" * 50)

#Hier werden die gRPC Methode ListStations aufgerufen und setzt Filter ein, nur wenn sie aber vom Client gefragt werden
def list_stations(stub, river=None, is_active=None, warning_level=None):
    print("\n--- Alle Stationen abrufen ---")
    request = pb2.ListStationsRequest()
    if river is not None:
        request.river = river
    if is_active is not None:
        request.is_active = is_active
    if warning_level is not None:
        request.warning_level = warning_level

    response = stub.ListStations(request, timeout=5.0)
    for s in response.stations:
        print_station(s)
    print(f"Insgesamt {len(response.stations)} Stationen gefunden.\n")

#Gibt eine Station anhand der ID zurück
def get_station(stub, station_id):
    print(f"\n--- Station {station_id} abrufen ---")
    request = pb2.GetStationRequest(station_id=station_id)
    station = stub.GetStation(request, timeout=5.0)
    print_station(station)

# Hier werden die aktuellen Messungen gerufen
def get_latest_measurement(stub, station_id):
    print(f"\n--- Neueste Messung für Station {station_id} ---")
    request = pb2.GetLatestMeasurementRequest(station_id=station_id)
    measurement = stub.GetLatestMeasurement(request, timeout=5.0)
    print_measurement(measurement)

# Hier werden die historischen Werte aufgerufen
def list_measurements(stub, station_id, from_time=None, to_time=None, warning_level=None, limit=10):
    print(f"\n--- Historische Messungen für Station {station_id} (Limit: {limit}) ---")
    request = pb2.ListMeasurementsRequest()
    request.station_id = station_id
    if limit is not None:
        request.limit = limit
    if from_time is not None:
        getattr(request, "from").CopyFrom(parse_timestamp(from_time))
    if to_time is not None:
        request.to.CopyFrom(parse_timestamp(to_time))
    if warning_level is not None:
        request.warning_level = warning_level

    response = stub.ListMeasurements(request, timeout=5.0)
    for m in response.measurements:
        print_measurement(m)
    print(f"{len(response.measurements)} Messungen empfangen.\n")

#Ruft aktuelle Warnungen auf 
def list_alerts(stub, river=None, warning_level=None):
    print("\n--- Aktuelle Hochwasser-Warnungen (Alerts) ---")
    request = pb2.ListAlertsRequest()
    if river is not None:
        request.river = river
    if warning_level is not None:
        request.warning_level = warning_level

    response = stub.ListAlerts(request, timeout=5.0)
    for a in response.alerts:
        print_measurement(a)
    print(f"Insgesamt {len(response.alerts)} Warnungen aktiv.\n")

# Hier wird ein Server Streaming Call geöffnet, wenn jemand eine Station abonniert
def subscribe_live(stub, station_id, warning_level=None, timeout=None):
    print(f"\n--- Live-Messungen für Station {station_id} abonnieren ---")
    print("Drücke Strg+C zum Abbrechen...\n")
    request = pb2.SubscribeMeasurementsRequest()
    request.station_id = station_id
    if warning_level is not None:
        request.warning_level = warning_level

    #Ein Iterator der neue Nachrichten verschickt, sobald der Server diese sendet
    stream = stub.SubscribeMeasurements(request, timeout=timeout)
    try:
        for measurement in stream:
            print(f"[{datetime.now().strftime('%H:%M:%S')}] Neues Live-Event empfangen:")
            print_measurement(measurement)
    except grpc.RpcError as e:
        if e.code() == grpc.StatusCode.CANCELLED:
            print("\nStream wurde vom Client beendet.")
        elif e.code() == grpc.StatusCode.DEADLINE_EXCEEDED:
            print("\nStream-Timeout (Deadline) abgelaufen.")
        else:
            print(f"\ngRPC Fehler: {e.code()} - {e.details()}")
    except KeyboardInterrupt:
        stream.cancel()
        print("\nAbonnement sauber abgebrochen (Server wurde benachrichtigt).")


def main():
    #Hier werden die Kommandozeilen definiert
    parser = argparse.ArgumentParser(description="FloodMonitor gRPC CLI Client")
    parser.add_argument("--host", default="localhost")
    parser.add_argument("--port", default=9090, type=int)
    parser.add_argument("--action", choices=["list", "get", "latest", "history", "alerts", "subscribe"],
                        default="list")
    parser.add_argument("--station", default="1")
    parser.add_argument("--river", default=None)
    parser.add_argument("--active", choices=["true", "false"], default=None)
    parser.add_argument("--warning-level", choices=["NORMAL", "WARNING", "CRITICAL", "UNKNOWN", "UNSPECIFIED"],
                        default=None)
    parser.add_argument("--from-time", default=None, help="ISO-Datum, z.B. 2026-11-28T09:00:00")
    parser.add_argument("--to-time", default=None, help="ISO-Datum, z.B. 2026-11-28T10:00:00")
    parser.add_argument("--limit", default=10, type=int)
    parser.add_argument("--timeout", default=None, type=float, help="Optionales Timeout für Subscribe in Sekunden")
    args = parser.parse_args()

    if pb2 is None or pb2_grpc is None:
        print("Fehler: Bitte führe zuerst die Code-Generierung für Python aus.")
        sys.exit(1)

    is_active = None
    if args.active == "true":
        is_active = True
    elif args.active == "false":
        is_active = False

    warning_level = parse_warning_level(args.warning_level)

    target = f"{args.host}:{args.port}"
    print(f"Verbinde mit gRPC-Server unter {target}...")

    with grpc.insecure_channel(target) as channel:
        stub = pb2_grpc.FloodMonitorServiceStub(channel)

        # Ruft je nachdem was ich haben will die passende Funktion auf
        try:
            if args.action == "list":
                list_stations(stub, river=args.river, is_active=is_active, warning_level=warning_level)
            elif args.action == "get":
                get_station(stub, args.station)
            elif args.action == "latest":
                get_latest_measurement(stub, args.station)
            elif args.action == "history":
                list_measurements(stub, args.station, from_time=args.from_time, to_time=args.to_time,
                                  warning_level=warning_level, limit=args.limit)
            elif args.action == "alerts":
                list_alerts(stub, river=args.river, warning_level=warning_level)
            elif args.action == "subscribe":
                subscribe_live(stub, args.station, warning_level=warning_level, timeout=args.timeout)
        except grpc.RpcError as e:
            print(f"\n[Fehler beim gRPC-Aufruf]")
            print(f"Status Code: {e.code()}")
            print(f"Details:     {e.details()}\n")


if __name__ == "__main__":
    main()