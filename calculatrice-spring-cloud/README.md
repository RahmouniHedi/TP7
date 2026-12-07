# TP4 - Spring Cloud : Eureka & Spring Cloud Gateway

---

## 1. Réponses aux Questions

### Partie A : Conception

#### Question A.4.1 : Découverte et correspondance nom / adresses
- **Composant :** Le serveur d'annuaire **Eureka Server** (`eureka-service`).
- **Mise à jour :**
  - À l'enregistrement initial au démarrage de chaque instance.
  - Périodiquement par les battements de cœur (*heartbeats*, toutes les 5s) et le rafraîchissement du registre client.
  - À la désinscription lors de l'arrêt ou après expiration du bail (*lease expiration*).

#### Question A.4.2 : Point d'entrée unique (Passerelle API)
- **Avantage :** Point de contact unique (`http://localhost:8888`), masquage de l'architecture interne et centralisation des fonctions transverses (sécurité, routage, CORS, documentation Swagger).
- **Inconvénient :** Point unique de défaillance potentiel (*Single Point of Failure*) et goulot d'étranglement / latence supplémentaire si non redondé.

#### Question A.4.3 : Équilibrage de charge (Round-Robin)
- **Répartition :** Chaque instance reçoit **3 requêtes**.
- **Perception client :** Non, le client ne s'en aperçoit pas car l'URL d'appel et la réponse retournée sont identiques.

---

### Partie B : L'Annuaire (`eureka-service`)

#### Question B.1 : Coexistence sur une même machine
Chaque microservice s'exécute dans une **JVM indépendante** et écoute sur un **port TCP distinct** (`8761`, `8081`, `8083`, `8082`, `8888`), évitant tout conflit de port.

---

### Partie C : Enregistrement dans l'Annuaire

#### Question C.1 : Nom de service vs Identifiant d'instance
- **Nom de service (`CALCUL-SERVICE`) :** Identifiant logique utilisé par les clients (Feign / Gateway) pour interroger Eureka et équilibrer la charge.
- **Identifiant d'instance (`calcul-service:8081`, `calcul-service:8083`) :** Clé unique pour Eureka permettant de gérer individuellement le cycle de vie et l'état de santé de chaque nœud.

#### Question C.2 : Lancement sans `--server.port=8083`
La seconde instance tenterait de se lier au port `8081` déjà utilisé, provoquant une erreur de démarrage `PortAlreadyInUseException` / `BindException: Address already in use`.

---

### Partie D : Client Déclaratif OpenFeign & Équilibrage de Charge

#### Question D.1 : Stratégie de répartition de charge
- **Traces observées :** Alternance systématique entre `[calcul-service:8081]` et `[calcul-service:8083]`.
- **Règle & Nom :** Sélection circulaire successive : stratégie du **Round-Robin** (tour de rôle) gérée par Spring Cloud LoadBalancer.

#### Question D.2 : Nom de service erroné dans Feign (`CALCUL-SERVIC`)
- **Statut obtenu :** `503 Service Unavailable`.
- **Bloc catch déclenché :** `catch (FeignException e)` dans `OperationController` car aucune instance n'est trouvée pour ce nom.

---

### Partie E : Passerelle Spring Cloud Gateway

#### Question E.1 : En-tête `Location` et en-têtes `X-Forwarded-*`
La passerelle transmet les en-têtes `X-Forwarded-Host: localhost:8888` et `X-Forwarded-Port: 8888`. Grâce à `server.forward-headers-strategy=framework`, `historique-service` génère l'en-tête `Location` avec le port public `8888`.

#### Question E.2 : Routage statique (E.3) vs dynamique (E.5)
- **Statique :** URL personnalisées et indépendantes des noms internes, mais **nécessite de modifier la passerelle** lors de l'ajout d'un service.
- **Dynamique :** Zéro configuration lors de l'ajout d'un service (découverte automatique via Eureka), mais impose le nom du service dans l'URI.

#### Question E.3 : Auto-routage de la passerelle vers elle-même
En mode dynamique, Eureka fournit toutes les instances enregistrées, y compris `GATEWAY-SERVICE`. La passerelle génère donc automatiquement une route vers `lb://GATEWAY-SERVICE`. Cela n'est pas gênant et permet d'accéder aux endpoints Actuator via ce préfixe.

---

### Questions de Synthèse

#### 1. Tableau comparatif TP3 vs TP4
| Aspect | TP3 | TP4 (Spring Cloud) | Étape d'Observation |
|---|---|---|---|
| **Nombre de programmes** | 2 microservices | 2 microservices + 1 annuaire + 1 passerelle + 1 réplica | B.5, C.5, E.2 |
| **Dépendances Maven** | `spring-boot-starter-web` | Starters Spring Cloud gérés par BOM | A.2, B.1, C.0, D.1, E.1 |
| **Adresse d'un service** | URL en dur (`localhost:8081`) | Résolution dynamique par nom via Eureka | C.5, D.1, E.5 |
| **Appel entre services** | `RestClient` / `RestTemplate` | Interface `@FeignClient` | D.1, D.2 |
| **Gestion des erreurs** | `HttpClientErrorException` | `FeignException` | D.2, D.4 |
| **Point d'entrée client** | Multiples ports (`8081`, `8082`) | Port unique `8888` | E.2, E.5 |
| **Multiples instances** | Inutilisées | Équilibrage Round-Robin (LoadBalancer) | C.5, D.4, E.3 |
| **Serveur embarqué** | Tomcat partout | Tomcat (métier) / Netty (passerelle réactive) | B.5, E.2 |
| **Tolérance aux pannes** | Échec immédiat | Bascule automatique sur instances saines | C.6 |
| **Organisation code** | Projets séparés | Multi-modules Maven | B.0 |
| **Documentation / Test** | Postman / curl | Swagger UI par service et agrégé sur passerelle | C.4, D.4, E.2, E.5 |
| **Classes de données** | Getters / Setters manuels | Annotations Lombok | C.1, C.7 |

#### 2. Trajet d'une requête de création d'opération
`POST http://localhost:8888/historique-service/operations` avec `{"operateur":"somme","a":1,"b":2}` :
1. **Client $\rightarrow$ Passerelle (8888) :** Route détectée `/historique-service/**`, résolution d'`HISTORIQUE-SERVICE` via Eureka.
2. **Passerelle $\rightarrow$ `historique-service` (8082) :** Requête transmise sur `/operations` avec en-têtes `X-Forwarded-*`.
3. **`historique-service` $\rightarrow$ `calcul-service` (8081/8083) :** Feign interroge LoadBalancer qui choisit une instance (Round-Robin) et exécute `somme(1, 2)`.
4. **`calcul-service` :** Calcule `1+2=3`, affiche la trace console et renvoie `3.0`.
5. **`historique-service` :** Enregistre l'opération, construit `Location: http://localhost:8888/historique-service/operations/1` et renvoie `201 Created`.
6. **Passerelle $\rightarrow$ Client :** Réponse HTTP 201 retransmise au client.

#### 3. Programmes intégrant Spring Cloud LoadBalancer
- **`historique-service`** (pour les appels Feign vers `CALCUL-SERVICE`).
- **`gateway-service`** (pour le routage `lb://`).

#### 4. Analyse des starters dans les `pom.xml`
- `eureka-client` : Présent dans `calcul-service`, `historique-service`, `gateway-service` (enregistrement / découverte).
- `openfeign` : Présent uniquement dans `historique-service` (client HTTP déclaratif).
- `gateway-server-webflux` : Présent uniquement dans `gateway-service` (moteur réactif de la passerelle).

#### 5. Problème de l'adresse en dur et solution
- **Problème :** Couplage fort à une IP/port fixe, impossibilité de mise à l'échelle dynamique ou de bascule en cas de panne.
- **Solution :** Annuaire Eureka (enregistrement logique) + OpenFeign / LoadBalancer (résolution et répartition automatique).

#### 6. Gestion d'état en mémoire et multi-instances
- **Conséquence :** Données désynchronisées entre les instances (non-respect du principe *stateless*).
- **Correction :** Déporter la persistance vers une base de données partagée (ex: PostgreSQL) ou un cache distribué (Redis).

#### 7. Rôle de `@EnableDiscoveryClient`
Active la découverte de services Eureka Client dans l'application. Bien qu'automatique dans les versions récentes de Spring Cloud dès que le starter est présent dans le classpath, elle permet d'expliciter le rôle du composant.

#### 8. Rôle de `@GetMapping` : Contrôleur vs Interface Feign
- **Contrôleur (`CalculController`) :** Déclare une route HTTP entrante gérée par Spring MVC.
- **Client Feign (`CalculClient`) :** Définit le modèle de la requête HTTP sortante générée automatiquement.

#### 9. Indépendance dans un projet multi-modules
Chaque module produit son propre JAR exécutable, tourne dans sa propre JVM sur son propre port, et possède un cycle de vie totalement indépendant.

#### 10. Origine de l'adresse dans la zone *Servers* de Swagger UI
Transmise par la passerelle via les en-têtes `X-Forwarded-*` et interprétée par `server.forward-headers-strategy=framework`.

#### 11. Fonctionnement de Lombok et exclusion du JAR
Lombok injecte le bytecode à la compilation (`javac`). Le code compilé contient déjà les méthodes, rendant la bibliothèque inutile à l'exécution (`<optional>true</optional>`).

---

## 2. Tableaux de Tests

### Étape D.4 : Tests directs sur `historique-service` (Port 8082)

| N° | Requête envoyée | Statut & Corps obtenus | Trace console instance |
|:--:|---|---|---|
| **1** | `POST /operations`<br>`{"operateur":"somme","a":8,"b":2}` | **201 Created**<br>`{"id":1,"operateur":"somme","a":8,"b":2,"resultat":10.0}`<br>`Location: http://localhost:8082/operations/1` | `[calcul-service:8081] somme 8+2` |
| **2** | `POST /operations`<br>`{"operateur":"produit","a":6,"b":7}` | **201 Created**<br>`{"id":2,"operateur":"produit","a":6,"b":7,"resultat":42.0}`<br>`Location: http://localhost:8082/operations/2` | `[calcul-service:8083] produit 6*7` |
| **3** | `POST /operations`<br>`{"operateur":"division","a":7,"b":2}` | **201 Created**<br>`{"id":3,"operateur":"division","a":7,"b":2,"resultat":3.5}`<br>`Location: http://localhost:8082/operations/3` | `[calcul-service:8081] division 7/2` |
| **4** | `POST /operations`<br>`{"operateur":"division","a":7,"b":0}` | **400 Bad Request**<br>`{"erreur":"Erreur : division par 0 impossible"}` | `[calcul-service:8083] division 7/0` |
| **5** | `POST /operations`<br>`{"operateur":"racine","a":9,"b":0}` | **400 Bad Request**<br>`{"erreur":"Operateur inconnu : racine"}` | *(Aucune trace)* |
| **6** | `GET /operations` | **200 OK**<br>Tableau JSON des opérations 1, 2 et 3 | *(Aucune trace)* |
| **7** | `GET /operations/2` | **200 OK**<br>`{"id":2,"operateur":"produit","a":6,"b":7,"resultat":42.0}` | *(Aucune trace)* |

---

### Étape E.2 : Tests via Passerelle en Routage Statique (Port 8888)

| N° | Requête envoyée | Statut & Corps obtenus | Instance ayant répondu / tracé |
|:--:|---|---|---|
| **1** | `GET /calcul/somme?a=2&b=3` | **200 OK**<br>`5` | `[calcul-service:8081]` |
| **2** | `GET /calcul/division?a=7&b=0` | **400 Bad Request**<br>`Erreur : division par 0 impossible` | `[calcul-service:8081]` |
| **3** | `GET /operations` | **200 OK**<br>Tableau JSON des opérations | `historique-service:8082` |
| **4** | `POST /operations`<br>`{"operateur":"soustraction","a":10,"b":4}` | **201 Created**<br>`{"id":4,"operateur":"soustraction","a":10,"b":4,"resultat":6.0}`<br>`Location: http://localhost:8888/operations/4` | `historique-service` $\rightarrow$ `[calcul-service:8081]` |
| **5** | `GET /calcul/somme/detail?a=2&b=3` | **200 OK**<br>`{"operation":"somme","a":2,"b":3,"resultat":5.0}` | `[calcul-service:8081]` |
| **6** | `GET /bonjour` | **404 Not Found**<br>Corps JSON d'erreur passerelle | Passerelle (aucune route) |

---

### Étape E.5 : Tests via Passerelle en Routage Dynamique (Port 8888)

| N° | Requête envoyée | Statut & Corps obtenus | Instance ayant répondu / tracé |
|:--:|---|---|---|
| **1** | `GET /calcul-service/calcul/somme?a=2&b=3` | **200 OK**<br>`5` | `[calcul-service:8081]` ou `:8083` |
| **2** | `GET /calcul-service/calcul/produit/6/7` | **200 OK**<br>`42` | `[calcul-service:8081]` ou `:8083` |
| **3** | `GET /historique-service/operations` | **200 OK**<br>Tableau JSON des opérations | `historique-service:8082` |
| **4** | `POST /historique-service/operations`<br>`{"operateur":"division","a":8,"b":4}` | **201 Created**<br>`{"id":5,"operateur":"division","a":8,"b":4,"resultat":2.0}`<br>`Location: http://localhost:8888/historique-service/operations/5` | `historique-service` $\rightarrow$ `calcul-service` |
| **5** | `GET /calcul/somme?a=2&b=3` | **404 Not Found**<br>Corps JSON d'erreur passerelle | Passerelle (pas de route sans préfixe) |
| **6** | `GET /gateway-service/actuator/gateway/routes` | **200 OK**<br>Tableau JSON des routes dynamiques | `gateway-service:8888` |

---

## 3. Captures d'Écran Requises

### 1. Tableau de bord Eureka
- **URL :** `http://localhost:8761`
- **Description :** Capture montrant les trois services (`CALCUL-SERVICE`, `HISTORIQUE-SERVICE`, `GATEWAY-SERVICE`), avec `CALCUL-SERVICE` ayant deux instances (ports 8081 et 8083).

![Tableau de bord Eureka](screenshots/01_eureka_dashboard.png)

---

### 2. Routes Actuator dynamiques
- **URL :** `http://localhost:8888/actuator/gateway/routes`
- **Description :** Capture montrant la liste JSON des routes en configuration dynamique (`CALCUL-SERVICE`, `HISTORIQUE-SERVICE`, `GATEWAY-SERVICE`).

![Routes Actuator dynamiques](screenshots/02_gateway_actuator_routes.png)

---

### 3. Swagger UI Passerelle - Configuration statique (E.2)
- **URL :** `http://localhost:8888/swagger-ui.html`
- **Description :** Capture montrant la liste *Select a definition* et la zone *Servers* en configuration statique (E.2).

![Swagger UI Passerelle - Configuration statique E.2](screenshots/03_swagger_gateway_static.png)

---

### 4. Swagger UI Passerelle - Configuration dynamique (E.5)
- **URL :** `http://localhost:8888/swagger-ui.html`
- **Description :** Capture montrant la liste *Select a definition* et la zone *Servers* en configuration dynamique (E.5).

![Swagger UI Passerelle - Configuration dynamique E.5](screenshots/04_swagger_gateway_dynamic.png)

---

### 5. Consoles des 5 instances
- **Description :** Capture d'écran des cinq consoles (ou de la fenêtre Services d'IntelliJ IDEA) montrant les lignes `started on port 8761, 8081, 8083, 8082 et 8888`.

![Consoles des 5 instances](screenshots/05_consoles_5_instances.png)

---

# TP5 - Spring Cloud Config

## Implementations realisees

- Nouveau module `config-service` sur le port `9999`, avec Config Server Git et enregistrement Eureka.
- `calcul-service` converti en Config Client avec Actuator refresh et verification des operandes.
- `historique-service` converti en Config Client avec `HistoriqueParams` et limite du nombre d operations.
- Repo Git externe `calculatrice-config-repo` cree comme repertoire frere du projet.
- Endpoints de configuration :
  - Direct on port 8081: `GET http://localhost:8081/calcul-service/calcul/config` (also available at `/calcul/config`)
  - Via gateway: `GET http://localhost:8888/calcul-service/calcul/config` (`/calcul-service` is stripped before forwarding)
  - `GET /operations/config`
- Profilisation `default`, `dev` et `prod` pour les deux services metiers.

## Questions TP5

### A.4
1. Eureka fournit la correspondance logique entre les noms de services et les adresses reelles des instances.
2. L annuaire doit etre consulte ou actualise lors de l enregistrement, du heartbeat, du retrait et du rafraichissement local du registre.
3. La passerelle reste un point d entree unique, mais Eureka permet de resoudre dynamiquement les services derriere elle.

### B.1
Le depot externe est necessaire pour separer les fichiers de configuration du code des microservices et permettre des commits independants.

### C.1-C.2
Le Config Server lit les fichiers du depot Git local. L URI utilisee est `file:///C:/9raya/TP-MicroServ/TP5/calculatrice-config-repo`.

### D.1-D.3
`optional:configserver:http://localhost:9999` charge les configurations depuis le serveur tout en permettant un demarrage sans blocage si le serveur est indisponible. Les proprietes des fichiers Git remplacent les proprietes locales ou sont ajoutees selon les priorites Spring.

### E.1-E.3
`@RefreshScope` recree les beans refreshables lors de `POST /actuator/refresh`. `@ConfigurationProperties` utilise le rebinding automatique pour `HistoriqueParams`; le controleur historique ne porte donc pas `@RefreshScope`.

### F.1-F.2
Le profil `dev` limite les operandes a `100` pour le calcul service et l historique a `3` operations. Le profil `prod` augmente les limites a `1 000 000` et `1000`.

### Synthese
1. Config Server centralise les proprietes; Eureka centralise la localisation des instances.
2. Une modification Git locale est chargee par le Config Server puis peut etre envoyee au client via Actuator refresh.
3. Les profils permettent une configuration differente selon l environnement.
4. `@Value` est rafraichi avec `@RefreshScope`.
5. `@ConfigurationProperties` peut etre automatiquement rebindee.
6. Le refresh est manuel dans ce TP; il ne surveille pas automatiquement le depot Git.
7. `optional:` empeche le Config Client de bloquer le demarrage si le serveur est indisponible.
8. Les proprietes communes viennent de `application.properties`.
9. Une instance observe ses propres parametres actifs apres profilage.
10. Eureka doit etre demarre avant les clients pour l enregistrement.
11. La separation Git rend les changements de configuration independants des builds applicatifs.

## Historique Git du depot de configuration

```text
8ff5364 Abaissement historique et mise a jour equipe
530f6ce Augmentation limite calculatrice a 2000
9554b5f Configuration initiale de la calculatrice
```

## Tableaux de tests TP5

| Etape | Requete | Resultat attendu |
|---|---|---|
| C.5 | `GET /calcul-service/default` | Proprietes calcul par defaut |
| C.5 | `GET /calcul-service/dev` | Limite operande 100 |
| C.5 | `GET /calcul-service/prod` | Limite operande 1 000 000 |
| C.5 | `GET /historique-service/dev` | Limite 3 operations |
| C.5 | `GET /application/default` | Proprietes communes |
| C.5 | `GET /inconnu-service/default` | Proprietes communes seulement |
| D.4/D.5 | `GET /calcul/config` | JSON avec limite, message, equipe, port et profil |
| D.6 | `POST /calcul/somme?a=1001&b=1` | 400, operande hors limite avec la limite active |
| E.1 | Modifier calcul Git puis refresh 8081/8083 | Nouvelle limite sans redemarrage |
| E.3 | Modifier historique/equipe puis refresh | Rebinding automatique historique et equipe |
| F.1 | Calcul 8081 avec `dev` | Limite 100 |
| F.2 | Calcul 8083 avec `prod` | Limite 1 000 000 |
| F.3 | Historique 8082 avec `dev` | 3 operations puis 409 Conflict |


---

# TP6 — Communication inter-services avec gRPC & Protocol Buffers

Ce document complète les sections TP4 et TP5 ci-dessus avec l'architecture TP6, les réponses complètes aux questions du TP, l'historique Git du dépôt de configuration (`calculatrice-config-repo` / `calculatrice-config-repo.zip`), les tableaux de tests et les captures d'écran disponibles dans `screenshots/`.

## 1. Architecture TP6 : gRPC & Protocol Buffers

### Services, ports REST & gRPC et dépendances

Dans le TP6, l'annuaire Eureka, Config Server, la passerelle Spring Cloud Gateway et les deux instances de `calcul-service` sont conservés, mais la communication interne synchrone entre `historique-service` et `calcul-service` bascule d'OpenFeign (REST/JSON) vers **gRPC sur HTTP/2** avec sérialisation binaire **Protocol Buffers (`proto3`)**.

| Service / Module | Rôle TP6 | Port HTTP / REST | Port gRPC (Netty) | Dépendances clés |
|---|---|---|---|---|
| `eureka-service` | Annuaire de services + métadonnées | `8761` | — | `spring-cloud-starter-netflix-eureka-server` |
| `config-service` | Serveur de configuration Git (`../calculatrice-config-repo`) | `9999` | — | `spring-cloud-config-server`, `eureka-client` |
| `calcul-service` (instance 1) | API REST conservée + **Serveur gRPC** (`CalculGrpcService`) | `8081` | `9091` | `spring-grpc-server-spring-boot-starter`, `grpc-services`, `protobuf-maven-plugin` |
| `calcul-service` (instance 2) | Réplica REST + **Serveur gRPC** | `8083` | `9093` | Idem (`--server.port=8083 --spring.grpc.server.port=9093`) |
| `historique-service` | API REST `/operations` + **Client gRPC** (`CalculGrpcClient`) | `8082` | — | `spring-grpc-client-spring-boot-starter`, `protobuf-maven-plugin` (`openfeign` conservé) |
| `gateway-service` | Point d'entrée REST unique (`lb://`) + Swagger UI agrégé | `8888` | — | `spring-cloud-starter-gateway-server-webflux`, `eureka-client` |

- **Versions :** Spring Boot `4.0.9`, Spring Cloud `2025.1.2`, Java `17`, BOM `spring-grpc-dependencies:1.0.3`, Protobuf `4.33.4`, gRPC Java `1.77.1`, `io.github.ascopes:protobuf-maven-plugin:4.0.3`.
- **Flux d'appel :**
  1. Le client externe appelle `gateway-service` (`8888`) ou `historique-service` (`8082`) en REST/JSON.
  2. `CalculGrpcClient` interroge `DiscoveryClient.getInstances("calcul-service")`, lit la métadonnée `grpc.port` (`9091` ou `9093`), choisit l'instance en Round-Robin (`AtomicInteger` + `Math.floorMod`) et réutilise un `ManagedChannel` HTTP/2 mis en cache dans `ConcurrentHashMap`.
  3. `CalculGrpcService` (`calcul-service`) valide la limite `calcul.max-operande` via `Environment`, exécute le calcul via `Calculatrice` et renvoie `CalculReponse` (ou lève une exception traduite par `CalculGrpcConfig` en `Status.INVALID_ARGUMENT`).

![Six configurations de lancement dans IntelliJ IDEA](screenshots/tp6_04_intellij_6_services.png)

*Volet Services d'IntelliJ IDEA montrant les 6 instances actives du TP6 : `EurekaServiceApplication`, `ConfigServiceApplication`, `CalculServiceApplication`, `CalculServiceApplication(1)`, `HistoriqueServiceApplication` et `GatewayServiceApplication`.*

---

## 2. Réponses aux questions du TP6

### Partie A — Conception et principes (A.4)

#### Question A.4.1 — Pourquoi adopter gRPC en interne tout en conservant REST à l'extérieur ?
- **En interne (`historique-service` $\rightarrow$ `calcul-service`) :** gRPC utilise **HTTP/2** (multiplexage, connexions persistantes) et **Protocol Buffers** (format binaire compact, typage fort, génération automatique de code), réduisant la latence et la taille des messages.
- **À l'extérieur (`gateway-service:8888`) :** REST/JSON reste directement consommable par les navigateurs, Swagger UI et les clients HTTP standards sans proxy gRPC-Web.

#### Question A.4.2 — Rôle du contrat `calcul.proto` et des options de génération Java
Le fichier `src/main/proto/calcul.proto` constitue le contrat partagé entre `calcul-service` et `historique-service` (les deux copies doivent être identiques) :
- `syntax = "proto3";` : syntaxe Protocol Buffers v3.
- `package calcul;` : espace de noms gRPC (`calcul.Calcul`).
- `option java_package = "com.exemple.calcul.grpc";` : package Java cible dans `target/generated-sources/protobuf/`.
- `option java_multiple_files = true;` : génère un fichier `.java` par message (`CalculRequest`, `CalculReponse`, etc.).
- `option java_outer_classname = "CalculProto";` : classe descripteur englobante.

#### Question A.4.3 — Comment `historique-service` découvre-t-il le port gRPC des instances de `calcul-service` ?
Eureka enregistre par défaut le port HTTP/REST (`server.port` = `8081` / `8083`). Pour exposer le port Netty gRPC (`9091` / `9093`), `../calculatrice-config-repo/calcul-service.properties` définit :
```properties
eureka.instance.metadata-map.grpc.port=${spring.grpc.server.port}
```
Chaque instance résout `${spring.grpc.server.port}` et publie `grpc.port` dans ses métadonnées Eureka ; `CalculGrpcClient` lit ensuite `instance.getMetadata().getOrDefault("grpc.port", "9090")`.

#### Question A.4.4 — Différence entre RPC unitaire (`Calculer`) et Server Streaming (`Table`), et Round-Robin
- **Unitaire (`rpc Calculer (CalculRequest) returns (CalculReponse)`) :** 1 requête $\rightarrow$ 1 réponse (`onNext` puis `onCompleted`).
- **Server Streaming (`rpc Table (CalculRequest) returns (stream CalculReponse)`) :** 1 requête $\rightarrow$ un flux de `N` réponses envoyées progressivement sur le même stream HTTP/2 avant `onCompleted`.
- **Équilibrage de charge :** `CalculGrpcClient` réalise un Round-Robin explicite via `AtomicInteger` et `Math.floorMod(compteur.getAndIncrement(), instances.size())` sur la liste retournée par `DiscoveryClient`, avec mise en cache des `ManagedChannel` dans `ConcurrentHashMap`.

---

### Partie B — Contrat Protobuf & Génération Maven (B.1 – B.2)

#### Question B.1 — Rôle de `protobuf-maven-plugin` et des 6 fichiers générés
Lors de `mvn compile`, `io.github.ascopes:protobuf-maven-plugin:4.0.3` lance `protoc` (`4.33.4`) et `protoc-gen-grpc-java` (`1.77.1`) et génère 6 fichiers dans `target/generated-sources/protobuf/com/exemple/calcul/grpc/` :
- `CalculRequest.java`, `CalculRequestOrBuilder.java`
- `CalculReponse.java`, `CalculReponseOrBuilder.java`
- `CalculProto.java`
- `CalculGrpc.java` (contient `CalculGrpc.CalculImplBase` pour le serveur et `newBlockingStub` / `newStub` / `newFutureStub` pour le client)

Ces fichiers étant régénérés à chaque compilation, il ne faut ni les éditer à la main ni versionner `target/` dans Git.

![Génération Protobuf et CalculGrpc.java dans IntelliJ](screenshots/tp6_01_protobuf_calculgrpc.jpg)

*Fenêtre IntelliJ montrant les 6 fichiers générés sous `target/generated-sources/protobuf/com.exemple.calcul.grpc`, `CalculGrpc.CalculImplBase` ouvert dans l'éditeur avec l'avertissement de fichier généré, et `BUILD SUCCESS` dans le terminal.*

#### Question B.2 — Types Protobuf, numéros de champs et BOM `spring-grpc-dependencies`
- Les numéros de champs (`= 1`, `= 2`, ..., `= 5`) identifient chaque champ en binaire (gain de bande passante et compatibilité ascendante/descendante tant que les tags ne sont pas réutilisés).
- Importer `spring-grpc-dependencies:1.0.3` dans `<dependencyManagement>` aligne toutes les versions de Spring gRPC, gRPC Java et Protobuf sans préciser `<version>` dans `<dependencies>`.

---

### Partie C — Serveur gRPC dans `calcul-service` (C.1 – C.3)

#### Question C.1 — Fonctionnement de `CalculGrpcService`
`@GrpcService` enregistre `CalculGrpcService` (qui étend `CalculGrpc.CalculImplBase`, implémentant `io.grpc.BindableService`) auprès du serveur gRPC Netty (`9091`/`9093`), en parallèle du serveur Tomcat REST (`8081`/`8083`). La méthode `calculer` pousse le résultat via `responseObserver.onNext(reponse)` puis termine l'appel par `responseObserver.onCompleted()`.

#### Question C.2 — Rôle de `CalculGrpcConfig` (`GrpcExceptionHandler`)
`CalculGrpcConfig` déclare un `@Bean GrpcExceptionHandler` qui intercepte `ArithmeticException` et `IllegalArgumentException` et les mappe vers `Status.INVALID_ARGUMENT.withDescription("Erreur : " + exception.getMessage()).asException()`. Sans ce handler, ces exceptions produiraient un statut générique `UNKNOWN` sans message métier exploitable.

![Erreur gRPC INVALID_ARGUMENT dans Postman](screenshots/tp6_03_postman_grpc_invalid_argument.png)

*Test gRPC Postman sur `localhost:9091` (`Calcul / Calculer`) avec `{"operateur": "division", "a": 7, "b": 0}` : retour `3 INVALID_ARGUMENT` (`54 ms`) avec `Erreur : Division par 0 impossible`.*

#### Question C.3 — Rôle de `grpc-services` et publication dynamique de `grpc.port`
`io.grpc:grpc-services` active **Server Reflection** (`grpc.reflection.v1.ServerReflection`) et **Health** (`grpc.health.v1.Health`), permettant à Postman ou `grpcurl` de découvrir automatiquement `calcul.Calcul/Calculer` et `calcul.Calcul/Table`. Chaque instance fixe son port (`spring.grpc.server.port=9091` ou `--spring.grpc.server.port=9093`) et `calcul-service.properties` publie `${spring.grpc.server.port}` dans Eureka sous `<grpc.port>`.

![Métadonnées gRPC et tableau de bord Eureka](screenshots/tp6_02_eureka_grpc_metadata.jpg)

*En haut (`http://localhost:8761/eureka/apps/CALCUL-SERVICE`) : XML de l'instance `8081` montrant `<grpc.port>9091</grpc.port>`. En bas (`http://localhost:8761`) : tableau de bord Eureka avec `CALCUL-SERVICE` `UP (2)` (`8083`, `8081`), `CONFIG-SERVICE` (`9999`), `GATEWAY-SERVICE` (`8888`) et `HISTORIQUE-SERVICE` (`8082`).*

---

### Partie D — Client gRPC, Load Balancing & Failover (D.1 – D.4)

#### Question D.1 — Conception de `CalculGrpcClient`
`CalculGrpcClient` combine `DiscoveryClient` (liste dynamique des instances `calcul-service`), `AtomicInteger` + `Math.floorMod` (Round-Robin thread-safe sans indice négatif), lecture de `metadata.getOrDefault("grpc.port", "9090")`, et `ConcurrentHashMap<String, ManagedChannel>` (`computeIfAbsent(adresse, channelFactory::createChannel)`) pour réutiliser les canaux HTTP/2.

#### Question D.2 — Traduction des erreurs gRPC en HTTP dans `OperationController`
- Opérateur inconnu ou `null` : `400 Bad Request` (`{"erreur": "Operateur inconnu : ..."}`) avant tout appel gRPC.
- `StatusRuntimeException` avec `Status.Code.INVALID_ARGUMENT` : `400 Bad Request` avec `e.getStatus().getDescription()`.
- Autre `StatusRuntimeException` (`UNAVAILABLE`, etc.) : `503 Service Unavailable` (`{"erreur": "calcul-service injoignable (gRPC <CODE>)"}`).
- `IllegalStateException` (aucune instance dans Eureka) : `503 Service Unavailable`.

#### Question D.3 — Comportement en cas d'arrêt d'une instance (Failover D.5)
Juste après l'arrêt d'une instance, `DiscoveryClient` peut encore la lister pendant quelques secondes le temps de l'expiration du bail Eureka (`10s`, éviction toutes les `5s`) et du rafraîchissement client (`5s`). Une fois l'instance retirée d'Eureka, toutes les requêtes suivantes basculent automatiquement sur l'instance restante (`201 Created`).

![Boucle de 10 requêtes POST /operations après arrêt d'une instance (D.5)](screenshots/tp6_05_failover_d5.png)

*Terminal PowerShell affichant la boucle de 10 requêtes `POST /operations` après retrait de l'instance arrêtée : les 10 requêtes retournent `201` (`id` 2 à 11, `resultat: 3.0`).*

#### Question D.4 — Pourquoi conserver `CalculClient.java` (OpenFeign) et `CalculController.java` (REST) ?
`CalculController` reste utilisé par les routes REST de la passerelle (`/calcul/**`, `/calcul-service/**`) et les tests directs. `CalculClient.java` (`@FeignClient`) et `spring-cloud-starter-openfeign` restent dans `historique-service` à titre de comparaison directe entre REST/OpenFeign et gRPC.

---

### Partie E — Refresh dynamique & Server Streaming (E.1 – E.4)

#### Question E.1 — Pourquoi `CalculGrpcService` n'a-t-il pas `@RefreshScope`, et comment lit-il `calcul.max-operande` ?
`@RefreshScope` crée un proxy CGLIB dynamique incompatible avec l'enregistrement direct des beans `BindableService` par Spring gRPC. `CalculGrpcService` injecte donc `org.springframework.core.env.Environment` et lit `env.getProperty("calcul.max-operande", Integer.class, Integer.MAX_VALUE)` à chaque appel, prenant immédiatement en compte tout `POST /actuator/refresh`.

#### Question E.2 — Effet d'un refresh sur une seule instance vs les deux instances (`calcul.max-operande=500`)
Si seul `8081` est rafraîchi après le commit `calcul.max-operande=500`, l'instance `8081` (`9091`) applique `max=500` tandis que `8083` (`9093`) garde `max=2000`, provoquant une alternance `400`/`201` pour `a=600` selon le Round-Robin. Il faut rafraîchir **les deux instances** (`8081` et `8083`) pour assurer un comportement uniforme.

#### Question E.3 — Fonctionnement du Server Streaming `rpc Table`
`rpc Table (CalculRequest) returns (stream CalculReponse)` permet à `CalculGrpcService.table(...)` d'émettre `b` messages successifs via `responseObserver.onNext(...)` espacés de `500 ms` avant d'appeler `responseObserver.onCompleted()`. Lors des tests en direct : `a=7, b=10` sur `:9091` a streamé 10 réponses en `5023 ms`, et `a=7, b=4` sur `:9093` en `2010 ms`.

#### Question E.4 — `newBlockingStub` vs `newStub` pour consommer un flux gRPC
`newBlockingStub` convient aux appels unitaires synchrones (`Calculer`) et fournit un `Iterator` bloquant pour un stream. Pour consommer `Table` de manière non bloquante côté serveur (ex. relais SSE ou WebFlux), on utiliserait le stub asynchrone `CalculGrpc.newStub(canal)` avec un `StreamObserver<CalculReponse>`.

---

## 3. Questions de synthèse (1 à 12)

1. **Comparaison TP5 (REST/OpenFeign) vs TP6 (gRPC/Protobuf) et étapes (A.3 $\rightarrow$ étapes) :**

   | Aspect | TP5 (REST / OpenFeign) | TP6 (gRPC / Protocol Buffers) | Étape(s) |
   |---|---|---|---|
   | Transport | HTTP/1.1 texte | HTTP/2 binaire multiplexé | A.3, C.4, D.4 |
   | Sérialisation | JSON / texte | Protocol Buffers (`proto3`) binaire | A.3, B.1, C.5 |
   | Contrat | Annotations MVC + `@FeignClient` | Fichier partagé `calcul.proto` | A.3, B.1, D.1 |
   | Génération de code | Runtime Feign | `protoc` + `protoc-gen-grpc-java` | A.3, B.1–B.2 |
   | Découverte port | Port HTTP Eureka (`8081`/`8083`) | `metadata-map.grpc.port` (`9091`/`9093`) | A.3, C.3, D.1 |
   | Serveurs embarqués | Tomcat uniquement | Tomcat (REST) + Netty (gRPC) | A.3, C.1, C.3 |
   | Client interne | `@FeignClient` (`CalculClient`) | `CalculGrpcClient` + `GrpcChannelFactory` | A.3, D.1, D.2 |
   | Équilibrage | Spring Cloud LoadBalancer | `AtomicInteger` + `Math.floorMod` | A.3, D.1, D.4 |
   | Erreurs | `FeignException` | `GrpcExceptionHandler` $\rightarrow$ `StatusRuntimeException` | A.3, C.2, D.2 |
   | Streaming | Non utilisé | Server Streaming (`rpc Table`) | A.3, E.3 |
   | Refresh dynamique | `@RefreshScope` | Lecture directe via `Environment` | A.3, E.1, E.2 |
   | Tests / Introspection | Swagger UI, HTTP | Postman gRPC (Reflection) + Swagger | A.3, C.5, D.4, E.3 |

2. **Schéma texte du trajet complet d'une requête `POST /historique-service/operations` :**

   ```text
   Client REST
     -> gateway-service (:8888) [StripPrefix=1, lb://HISTORIQUE-SERVICE via Eureka]
     -> historique-service (:8082) [OperationController.creer -> CalculGrpcClient]
     -> DiscoveryClient.getInstances("calcul-service") + metadata grpc.port (9091/9093)
     -> Round-Robin AtomicInteger + ManagedChannel en cache (HTTP/2)
     -> calcul-service (:9091 ou :9093) [CalculGrpcService.calculer]
     -> Environment.getProperty("calcul.max-operande") + Calculatrice
     -> CalculReponse (ou CalculGrpcConfig INVALID_ARGUMENT)
     -> historique-service enregistre Operation + Location (:8888 via X-Forwarded-*)
     -> gateway-service (:8888) -> HTTP 201 Created au Client REST
   ```

3. **Coexistence des ports :** Les 6 processus occupent 8 ports TCP distincts (`8761`, `9999`, `8081`/`9091`, `8083`/`9093`, `8082`, `8888`), sans conflit entre Tomcat (REST) et Netty (gRPC / Gateway WebFlux).
4. **Dépendances `pom.xml` :** `calcul-service` embarque `spring-grpc-server-spring-boot-starter` et `grpc-services`; `historique-service` embarque `spring-grpc-client-spring-boot-starter` (en conservant `openfeign`); les deux utilisent le BOM `spring-grpc-dependencies:1.0.3` et `protobuf-maven-plugin:4.0.3`.
5. **Port `grpc.port` dans `metadata-map` :** Conserver `8081`/`8083` comme port principal Eureka évite de casser le routage HTTP de `gateway-service`, Swagger et Actuator.
6. **Cache `ConcurrentHashMap<String, ManagedChannel>` et `AtomicInteger` :** Réutilise les connexions HTTP/2 persistantes en mode thread-safe ; en production, il faudrait ajouter la fermeture/purge des canaux d'instances supprimées.
7. **`@RefreshScope` vs `Environment` :** `CalculController`/`ConfigController` utilisent `@RefreshScope` (MVC), tandis que `CalculGrpcService` interroge `Environment` à chaque requête pour rester un `BindableService` non proxifié.
8. **Chaîne de propagation des erreurs :** `ArithmeticException`/`IllegalArgumentException` $\rightarrow$ `CalculGrpcConfig` (`INVALID_ARGUMENT`) $\rightarrow$ `StatusRuntimeException` $\rightarrow$ `OperationController` (`400 Bad Request` ou `503 Service Unavailable`).
9. **Évolution du contrat `.proto` :** Ne jamais modifier/réutiliser les tags existants (`1..5`), ajouter uniquement de nouveaux champs optionnels et garder les fichiers `.proto` synchronisés (ou dans un module partagé).
10. **Architecture hybride Edge REST + Internal gRPC :** Accessibilité universelle à l'extérieur via la passerelle REST et performance/typage binaire entre microservices internes.
11. **Modes gRPC et streaming (`Table`) :** Unary, Server Streaming, Client Streaming et Bidirectional Streaming ; le *Server Streaming* émet les résultats dès qu'ils sont calculés.
12. **Compilation et lancement sans IntelliJ IDEA (depuis `calculatrice-spring-cloud/`) :**

    ```powershell
    mvn clean package
    ```

    Puis dans 6 terminaux distincts, dans l'ordre :

    ```powershell
    java -jar eureka-service\target\eureka-service-0.0.1-SNAPSHOT.jar
    java -jar config-service\target\config-service-0.0.1-SNAPSHOT.jar
    java -jar calcul-service\target\calcul-service-0.0.1-SNAPSHOT.jar
    java -jar calcul-service\target\calcul-service-0.0.1-SNAPSHOT.jar --server.port=8083 --spring.grpc.server.port=9093
    java -jar historique-service\target\historique-service-0.0.1-SNAPSHOT.jar
    java -jar gateway-service\target\gateway-service-0.0.1-SNAPSHOT.jar
    ```

---

## 4. Historique Git du dépôt de configuration (`TP6`)

Le dépôt externe `../calculatrice-config-repo` (incluant `.git/`) est également archivé dans [`calculatrice-config-repo.zip`](calculatrice-config-repo.zip).

Sortie exacte de `git -C ../calculatrice-config-repo log --oneline` :

```text
efb2c3d Port gRPC de calcul-service publie dans Eureka
ee46e00 Reset historique-service pour TP6
8ff5364 Abaissement historique et mise a jour equipe
530f6ce Augmentation limite calculatrice a 2000
9554b5f Configuration initiale de la calculatrice
```

---

## 5. Tableaux de tests TP6 (C.5, D.4, E.1, E.2 et E.3)

### Étape C.5 — Eureka & appels gRPC directs (`localhost:9091` / `9093`)

| N° | Requête / Cible | Statut gRPC / HTTP | Réponse attendue / observée | Instance ayant tracé |
|:--:|---|---|---|---|
| **1** | `GET http://localhost:8761/eureka/apps/CALCUL-SERVICE` | `200 OK` (HTTP) | XML avec `<grpc.port>9091</grpc.port>` et `<grpc.port>9093</grpc.port>` | `eureka-service:8761` |
| **2** | Server Reflection sur `:9091` et `:9093` | `0 OK` (gRPC) | `calcul.Calcul`, `grpc.health.v1.Health`, `grpc.reflection.v1.ServerReflection` | `:9091` / `:9093` |
| **3** | Postman gRPC `:9091` `Calcul/Calculer` `{"operateur":"somme","a":8,"b":2}` | `0 OK` (gRPC) | `resultat: 10.0`, `port: 8081` | `[calcul-service:8081] gRPC somme 8,2` |
| **4** | Postman gRPC `:9093` `Calcul/Calculer` `{"operateur":"produit","a":6,"b":7}` | `0 OK` (gRPC) | `resultat: 42.0`, `port: 8083` | `[calcul-service:8083] gRPC produit 6,7` |
| **5** | Postman gRPC `:9091` `Calcul/Calculer` `{"operateur":"division","a":7,"b":0}` | `3 INVALID_ARGUMENT` | `Erreur : Division par 0 impossible` | `[calcul-service:8081] gRPC division 7,0` |
| **6** | Postman gRPC `:9091` `Calcul/Calculer` `{"operateur":"somme","a":5000,"b":1}` | `3 INVALID_ARGUMENT` | `Erreur : operande hors limite (max 2000)` | `:9091` |

### Étape D.4 — Tests REST via `historique-service` (`8082`) et `gateway-service` (`8888`)

| N° | Requête | Statut HTTP | Réponse attendue / observée | Instance ayant tracé |
|:--:|---|---|---|
| **1** | `POST http://localhost:8082/operations` `{"operateur":"somme","a":8,"b":2}` | `201 Created` | `{"id":1,"operateur":"somme","a":8,"b":2,"resultat":10.0}` | `historique-service` $\rightarrow$ `9093` puis `9091` (Round-Robin) |
| **2** | `POST http://localhost:8888/historique-service/operations` `{"operateur":"produit","a":6,"b":7}` | `201 Created` | `{"id":2,"operateur":"produit","a":6,"b":7,"resultat":42.0}` | `gateway-service` $\rightarrow$ `historique-service` $\rightarrow$ `9091` / `9093` |
| **3** | `POST http://localhost:8082/operations` `{"operateur":"division","a":7,"b":0}` | `400 Bad Request` | `{"erreur":"Erreur : Division par 0 impossible"}` | `historique-service` $\rightarrow$ `calcul-service` |
| **4** | `POST http://localhost:8082/operations` `{"operateur":"somme","a":5000,"b":1}` | `400 Bad Request` | `{"erreur":"Erreur : operande hors limite (max 2000)"}` | `historique-service` $\rightarrow$ `calcul-service` |
| **5** | `POST http://localhost:8082/operations` `{"operateur":"modulo","a":5,"b":2}` | `400 Bad Request` | `{"erreur":"Operateur inconnu : modulo"}` | `OperationController` |
| **6** | Boucle 1..10 `POST /operations` après arrêt d'une instance (D.5) | `201 Created` ($\times 10$) | `{"id":2..11,"operateur":"somme","a":1,"b":2,"resultat":3.0}` | L'instance restante uniquement |

### Étape E.1 — Configuration initiale (`max-operande=2000`)

| N° | Requête | Statut HTTP | Réponse attendue / observée | Instance ayant tracé |
|:--:|---|---|---|
| **1** | `GET http://localhost:9999/calcul-service/default` | `200 OK` | `calcul.max-operande=2000`, `eureka.instance.metadata-map.grpc.port=${spring.grpc.server.port}` | `config-service:9999` |
| **2** | `GET http://localhost:8081/calcul/config` | `200 OK` | `maxOperande: 2000`, `port: 8081`, `profil: "default"` | `calcul-service:8081` |
| **3** | `POST http://localhost:8082/operations` `{"operateur":"somme","a":600,"b":1}` | `201 Created` | `resultat: 601.0` (`600 <= 2000`) | `historique-service` $\rightarrow$ `9091` / `9093` |

### Étape E.2 — Refresh dynamique (`calcul.max-operande=500`)

| N° | Requête | Statut HTTP | Réponse attendue / observée | Instance ayant tracé |
|:--:|---|---|---|
| **1** | Commit `calcul.max-operande=500`, puis `POST http://localhost:8081/actuator/refresh` | `200 OK` | `["calcul.max-operande"]` | `calcul-service:8081` |
| **2** | `POST http://localhost:8083/actuator/refresh` | `200 OK` | `["calcul.max-operande"]` | `calcul-service:8083` |
| **3** | `POST http://localhost:8082/operations` `{"operateur":"somme","a":600,"b":1}` | `400 Bad Request` | `{"erreur":"Erreur : operande hors limite (max 500)"}` | `historique-service` $\rightarrow$ `9091` / `9093` |
| **4** | `POST http://localhost:8082/operations` `{"operateur":"somme","a":400,"b":1}` | `201 Created` | `resultat: 401.0` | `historique-service` $\rightarrow$ `9091` / `9093` |

### Étape E.3 — Server Streaming `calcul.Calcul/Table`

| N° | Requête gRPC | Statut gRPC | Réponse observée | Instance ayant tracé |
|:--:|---|---|---|---|
| **1** | `localhost:9091` `calcul.Calcul/Table` `{"a":7,"b":10}` | `0 OK` | 10 réponses streamées (`7..70`, `port=8081`) en `5023 ms` | `calcul-service:9091` |
| **2** | `localhost:9093` `calcul.Calcul/Table` `{"a":7,"b":4}` | `0 OK` | 4 réponses streamées (`7..28`, `port=8083`) en `2010 ms` | `calcul-service:9093` |


---

# TP7 — Spring AI : Microservices « Calculatrice » Agentiques avec MCP et Groq

Voir le rapport complet TP7 dans [../README.md](../README.md) :
- Modules ajoutés/modifiés : `calcul-service` (`CalculTools`), `historique-service` (`HistoriqueTools`), `assistant-service` (`CalculatriceAgent`, `AssistantController`), `config-service` (URI vers `TP7/calculatrice-config-repo`), `gateway-service` (routage dynamique Eureka + `assistant-service` dans Swagger UI).
- Dépôt de configuration archivé avec son historique Git complet dans `calculatrice-config-repo.zip`.
