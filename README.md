# DEZSYS_GK71_FLOODMONITOR_REST_gRPC
### Aufgabe

Das Ziel der Aufgabe war es, unseres bestehendes Floodmonitor um eine gRPC-Schnittstelle auf Basis von HTTP/2 und Protocl Buffers zu erweitern.

## Warum um eine gRPC Schnittstelle erweitern?

#### Das Problem bei REST

Wenn ein externer Monitor die neusten Messungen anzeigen will muss er in einer Schleife jede Sekunde HTTP GET Anfragen an den Server schicken, damit er diese anzeigen kann, dadurch entsteht aber ein Overhead wie eine CPU Last.

#### Lösung mit gRPC

Hierbei bleibt alles gleich, also die Geschäftslogik und alles andere ist gleich, nur ist der Unterschied, dass ein gRPC Server auf dem Port 9090 läuft, dadurch erhält der Client wenn er einen Stream öffnet die neusten Daten in Echtzeit.

## gRPC

ist ein sprachunabhängiges Open Source Framework für Remote Procedure Calls. Es Funktion so:  

1. Zuerst wird der Vertrag definiert mit den ganzen messages und Service, dann wird der automatische Code generiert mithilfe von Protobuf. 
2. Die Anfrage wird dann über eine HTTP/2 Verbindung gesendet. HTTP/2 hat ein Vorteil dass es Multiplexing ist, also es kann gleichzeitig hundert Antworten und Anfragen kommen 
3. Am Ende schickt der Server meine Anfrage an den Service, ruft dann die Funktion auf und schickt mir die Antwort zurück.

## Protocol Buffers

ist ein Plattformunabhängiges Binärformat zur Serialisierung von strukturierten Daten. 

1. Schema in der . proto Datei → alle benötigten Datenstrukturen und Dienste werden in der . proto Datei definiert
2. Code Generierung →  Der Compiler erzeugt in der . proto Datei automatische Klassen (Daten Klassen)
3. Binäre Übertragung →  Statt Namen zu jeder Nachricht mitzusenden, nutzt Protobuf eindeutige Numern (Tags)
