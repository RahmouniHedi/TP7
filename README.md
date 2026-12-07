# TP7 — Spring AI : Microservices « Calculatrice » Agentiques avec MCP et Groq

Ce dépôt contient l'évolution du projet `calculatrice-spring-cloud` (TP4 → TP5 → TP6 → **TP7**) avec **Spring AI 2.0.3**, **Model Context Protocol (MCP)** en transport Streamable HTTP / Stateless, et le LLM **`openai/gpt-oss-120b`** hébergé sur **GroqCloud**.

---

## 1. Architecture TP7 : Microservices Spring Cloud + Serveurs MCP + Agent Spring AI

### Vue d'ensemble des 7 programmes et ports

| Programme | Module | Port HTTP / REST | Port gRPC | Rôle TP7 |
|---|---|---:|---:|---|
| `eureka-service` | `eureka-service` | `8761` | — | Annuaire de services Eureka |
| `config-service` | `config-service` | `9999` | — | Serveur de configuration Git (`calculatrice-config-repo`) |
| `calcul-service` (instance 1) | `calcul-service` | `8081` | `9091` | API REST `/calcul/*` + Serveur gRPC + **Serveur MCP** (`POST /mcp`, 4 outils) |
| `calcul-service` (instance 2) | `calcul-service` | `8083` | `9093` | Réplica REST + gRPC + **Serveur MCP** (`--server.port=8083 --spring.grpc.server.port=9093`) |
| `historique-service` | `historique-service` | `8082` | — | API REST `/operations` + Client gRPC (`CalculGrpcClient`) + **Serveur MCP** (`POST /mcp`, 3 outils) |
| `assistant-service` | `assistant-service` | `8090` | — | **Nouvel agent IA Spring AI** : `GET /chat`, `GET /outils`, `ChatClient` + `ChatMemory` + Client MCP + Groq |
| `gateway-service` | `gateway-service` | `8888` | — | Passerelle WebFlux en **routage dynamique** (`discovery.locator.enabled=true`) + Swagger UI agrégé |

### Historique Git du dépôt de configuration (`calculatrice-config-repo`)

```text
5fbbb5b Desactiver replay-reasoning-content pour Groq (Spring AI 2.0.3)
e8d6ab4 Fix endpoint MCP complet derriere la passerelle (F.2)
8834f63 Mode MCP STATELESS pour repartition de charge (F.2)
bcf7090 Serveurs MCP derriere la passerelle (F.2)
127d84e Retour traces INFO Spring AI (E.1)
f2eb930 Activation traces DEBUG Spring AI (E.1)
45a0386 Configuration d'assistant-service
fa7da6d Serveur MCP d'historique-service
e580bbc Serveur MCP de calcul-service
efb2c3d Port gRPC de calcul-service publie dans Eureka
ee46e00 Reset historique-service pour TP6
8ff5364 Abaissement historique et mise a jour equipe
530f6ce Augmentation limite calculatrice a 2000
9554b5f Configuration initiale de la calculatrice
```

> **Note de sécurité :** La clé d'API Groq (`GROQ_API_KEY`) est lue uniquement depuis la variable d'environnement `${GROQ_API_KEY}` dans `assistant-service/src/main/resources/application.properties` et n'apparaît dans aucun dépôt (`git grep gsk_` ne retourne rien).

---

## 2. Réponses aux questions du TP7

### Partie A — Du TP6 aux microservices agentiques (A.4)

1. **Impact d'une description vide ou trompeuse sur `division` :**
   Le LLM ne voit ni le code Java ni la logique interne de l'outil : il choisit quel outil appeler uniquement à partir de son nom, de sa description et de la description de ses paramètres. Si la description de `division` est vide ou trompeuse (par exemple « additionne deux nombres »), le LLM risque d'appeler `somme` au lieu de `division`, d'inverser dividende et diviseur, ou de passer des arguments invalides.

2. **Pourquoi interdire au LLM de calculer lui-même :**
   - **Fiabilité :** un LLM prédit des jetons de texte de façon probabiliste et peut commettre des erreurs de calcul (ou ignorer des règles métier comme `calcul.max-operande` ou la division par zéro).
   - **Rôle des microservices :** toute la logique métier et les règles de validation doivent rester encapsulées dans `calcul-service` (et tracées dans ses consoles), tandis que l'agent ne fait qu'orchestrer.

3. **Compatibilité avec les clients existants et avantage microservices :**
   Non, les clients existants (Swagger UI en REST sur `/calcul/*` et `historique-service` en gRPC sur `9091`/`9093`) ne sont pas affectés car le serveur MCP (`POST /mcp`) s'ajoute sans modifier ni le contrôleur REST ni le service gRPC. C'est un avantage clé des microservices : la logique métier (`Calculatrice`) est réutilisée à l'identique derrière plusieurs protocoles/contrats adaptés à différents types de clients.

4. **Qui appelle `calcul-service` lors de l'enregistrement, et que resterait-il sans Groq :**
   C'est `historique-service` (dans `HistoriqueTools.enregistrerOperation`) qui appelle `calcul-service` via le client **gRPC** (`CalculGrpcClient`, avec découverte Eureka et métadonnée `grpc.port` du TP6). Si l'on retirait Groq, il ne resterait de l'agent qu'une coquille technique (contrôleur REST `/chat`, mémoire `ChatMemory` et client MCP connecté aux 7 outils) incapable de comprendre une phrase en français ou de choisir quel outil appeler.

5. **Propriétés dans le dépôt Git vs secret exclu :**
   Le nom du serveur MCP (`spring.ai.mcp.server.name`), les URL des serveurs MCP (`spring.ai.mcp.client.streamable-http.connections.*.url`), le nom du modèle (`spring.ai.openai.chat.model`), l'adresse de l'API Groq (`spring.ai.openai.base-url`) et la température (`spring.ai.openai.chat.temperature`) ont tous leur place dans `calculatrice-config-repo`. En revanche, la **clé d'API Groq** (`gsk_...`) ne doit **jamais** y figurer, car le dépôt Git et les endpoints `/actuator/env` ou `/config-service/...` sont lisibles et un secret poussé sur Git serait compromis.

---

### Partie B — `calcul-service` devient un serveur MCP (B.1 – B.3)

- **Question B.1 (REST vs gRPC vs MCP dans `calcul-service`) :**
  `CalculController`, `CalculGrpcService` et `CalculTools` ont en commun de déléguer la logique métier à `Calculatrice` et d'appliquer la limite `calcul.max-operande`. Ils se distinguent par leur protocole et leur format d'entrée/sortie : REST/JSON ou texte sur HTTP (`@RestController`), Protobuf binaire sur HTTP/2 (`@GrpcService`), et JSON-RPC sur `POST /mcp` (`@McpTool`). On n'a pas annoté `CalculController` avec `@McpTool` afin de séparer les responsabilités : les contrôleurs retournent des `ResponseEntity` HTTP avec codes d'erreur HTTP et annotations Swagger, alors que les outils MCP doivent exposer des signatures simples, des descriptions dédiées au LLM et des retours/exceptions adaptés à un agent.

- **Question B.2 (Message d'erreur explicite dans `division`) :**
  Dans `division`, on transforme `ArithmeticException` en `IllegalArgumentException("Erreur : " + e.getMessage())` au lieu de retourner `-1` ou `0`, parce que le résultat d'un outil MCP est lu par le **LLM** (et non par un programme vérifiant un code sentinelle). Un nombre comme `-1` ou `0` serait interprété par le LLM comme un vrai quotient mathématique, alors qu'une erreur explicite lui permet d'expliquer à l'utilisateur que la division par zéro est impossible.

- **Question B.3 (Factorisation de `calcul.max-operande`) :**
  Pour ne pas répéter `verifierLimite` dans `CalculController`, `CalculGrpcService` et `CalculTools`, on peut soit :
  1. Déplacer la vérification de limite directement dans le service métier `Calculatrice` (en y injectant `Environment` ou un bean `@ConfigurationProperties`), afin que REST, gRPC et MCP héritent automatiquement de la même validation ;
  2. Ou créer un bean `@ConfigurationProperties(prefix = "calcul")` / composant validateur partagé injecté dans les trois couches d'exposition.

---

### Partie C — `historique-service` devient un serveur MCP (C.1 – C.2)

- **Question C.1 (Code commun entre `HistoriqueTools.enregistrerOperation` et `OperationController.creer`) :**
  Les deux méthodes valident l'opérateur dans `OPERATEURS`, appellent `calculGrpcClient.calculer(operateur, a, b)` en gRPC, gèrent `StatusRuntimeException` (`INVALID_ARGUMENT` vs service injoignable) et `IllegalStateException`, puis enregistrent l'opération via `operationService.ajouter(...)`. Pour éviter cette duplication, on peut déplacer la méthode complète `creerEtCalculer(operateur, a, b)` dans `OperationService` (ou un service applicatif dédié) et ne garder dans `OperationController` et `HistoriqueTools` que la mise en forme (respectivement `ResponseEntity` HTTP et chaîne de texte pour le LLM).

- **Question C.2 (Pourquoi `historique-service` appelle `calcul-service` en gRPC au lieu de laisser l'agent faire deux appels MCP) :**
  C'est `historique-service` qui doit garantir l'intégrité et la justesse du résultat enregistré dans l'historique. Si l'agent appelait `calcul-service` puis transmettait lui-même le résultat à `historique-service`, le LLM pourrait modifier, arrondir ou halluciner un résultat avant de l'enregistrer, ou enregistrer un calcul non vérifié. En déléguant le calcul via gRPC à l'intérieur d'un seul outil `enregistrerOperation`, l'opération enregistrée provient toujours de `calcul-service`.

---

### Partie D — L'agent `assistant-service` (D.1 – D.4)

- **Question D.1 (Cheminement de la question 5 et nombre d'aller-retours pour la question 6) :**
  Pour la question 5 (*« Enregistre dans l'historique la somme de 8 et 2 »*) :
  1. Client (Swagger UI) → `assistant-service` (`GET /chat?question=...`)
  2. `assistant-service` → **Groq** (HTTPS `/openai/v1/chat/completions` avec prompt système + historique + question + schémas des 7 outils)
  3. Groq répond par une demande d'appel d'outil `enregistrerOperation({"operateur":"somme","a":8,"b":2})`
  4. `assistant-service` → `historique-service` (`POST /mcp` `tools/call` `enregistrerOperation`)
  5. `historique-service` (`CalculGrpcClient`) consulte **Eureka** (`8761`), lit `grpc.port` (`9091` ou `9093`), puis envoie un appel **gRPC** `Calculer` vers `calcul-service`
  6. `calcul-service` exécute le calcul, affiche `[calcul-service:909x/808x] gRPC somme 8,2`, renvoie `CalculReponse` à `historique-service`
  7. `historique-service` stocke l'opération n°1 et renvoie la phrase résultat MCP à `assistant-service`
  8. `assistant-service` → **Groq** (HTTPS avec le résultat de l'outil) → Groq rédige la réponse finale en français → renvoyée au client.
  Pour la **question 6** (*« Enregistre aussi le produit de 6 par 7, puis la division de 7 par 2 »*), comme `openai/gpt-oss-120b` exécute un appel d'outil par tour, il faut **3 aller-retours HTTPS vers Groq** : 1er pour demander `enregistrerOperation(produit, 6, 7)`, 2e pour demander `enregistrerOperation(division, 7, 2)`, et 3e pour rédiger la réponse finale.

- **Question D.2 (Répartition de charge MCP directe vs gRPC en D.4) :**
  Lorsqu'on envoie 6 fois la question 2 (`Combien font 8 plus 2 ?`) dans la configuration D.4, toutes les traces `MCP somme` apparaissent uniquement sur **l'instance `8081`**, car `assistant-service.properties` fixe directement `spring.ai.mcp.client.streamable-http.connections.calcul.url=http://localhost:8081` (le client MCP ignore Eureka et l'instance `8083`). En revanche, lors de 6 envois de la question 5, les traces `gRPC somme` alternent bien entre `8081` (`9091`) et `8083` (`9093`), car `CalculGrpcClient` dans `historique-service` interroge Eureka (`DiscoveryClient`) et applique un Round-Robin explicite.

- **Question D.3 (`conversation=autre` et persistance de la mémoire) :**
  En renvoyant *« Et maintenant, multiplie le résultat de la première par 3 »* avec `conversation=autre`, l'agent ne connaît pas le résultat précédent (`10`), car `ChatMemory` isole les historiques par `conversationId` : la conversation `"autre"` est vide. Il répond donc qu'il ne connaît pas le calcul précédent (ou demande une précision / répond `JE NE SAIS PAS`). Pour que la mémoire survive à un redémarrage d'`assistant-service`, il faudrait remplacer le stockage par défaut en mémoire vive (`InMemoryChatMemoryRepository`) par un `ChatMemoryRepository` persistant en base de données (ex. `JdbcChatMemoryRepository` avec PostgreSQL/MySQL ou Redis).

- **Question D.4 (Suppression temporaire de la consigne « tu ne calcules jamais toi-même ») :**
  Sans cette consigne explicite dans le prompt système, pour un calcul trivial comme `8 + 2`, le LLM a tendance à répondre directement `10` de mémoire sans émettre d'appel d'outil MCP : aucune trace `MCP somme` n'apparaît alors dans la console de `calcul-service`. Cela montre l'importance critique du prompt système pour contraindre l'usage des outils.

---

### Partie E — Comprendre ce que voit le LLM (E.1 – E.2)

- **Question E.1 (Nombre de requêtes HTTP vers Groq) :**
  - Question 2 (*« Combien font 8 plus 2 ? »*) provoque **2 requêtes HTTP** vers Groq : la première envoie le prompt système, la mémoire, la question et les 7 définitions d'outils (Groq répond par un `tool_call` `somme`), et la seconde ajoute en plus dans les messages l'appel d'outil demandé par l'assistant ainsi que le **résultat de l'outil** (`10`) retourné par `calcul-service` afin que Groq rédige la phrase finale.
  - Question 1 (*« Bonjour, que sais-tu faire ? »*) ne provoque qu'**1 seule requête HTTP**, car aucun outil n'est nécessaire.

- **Question E.2 (Inconvénient d'envoyer des centaines d'outils à chaque requête) :**
  Si une architecture exposait des centaines d'outils envoyés dans chaque requête :
  1. **Taille du prompt et latence :** le nombre de jetons explose (risque de dépasser la fenêtre de contexte ou les quotas).
  2. **Coût :** les jetons des schémas JSON sont facturés/consommés à chaque appel, même pour un simple « Bonjour ».
  3. **Qualité du choix du LLM :** noyé sous des centaines de descriptions proches, le modèle se trompe plus souvent d'outil ou de paramètres.

---

### Partie F — L'agent derrière la passerelle (F.1 – F.3)

- **Question F.1 (Comparaison des URL MCP D.4 vs F.2 et rôle de la passerelle) :**
  - En **D.4** (`http://localhost:8081`), l'adresse est codée en dur vers une seule instance (comme en TP4 E.2) : pas de découverte Eureka ni d'équilibrage vers `8083`.
  - En **F.2** (`http://localhost:8888/calcul-service`), le client MCP passe par la passerelle dynamique (équivalent fonctionnel de `lb://CALCUL-SERVICE` en TP4 E.3).
  C'est **Spring Cloud Gateway** (via `ReactiveCompositeDiscoveryClient` + `LoadBalancerClientFilter` interrogant Eureka) qui joue pour MCP le rôle que jouait `LoadBalancer` pour OpenFeign au TP4 et `CalculGrpcClient` pour gRPC au TP6.

- **Question F.2 (Alternative *sticky session* en mode `STREAMABLE`) :**
  En mode `STREAMABLE`, on pourrait conserver les sessions MCP tout en gardant plusieurs instances en configurant une **affinité de session (*sticky session*)** dans la passerelle (routage constant d'un même `Mcp-Session-Id` ou client vers la même instance backend). **Inconvénient :** si l'instance qui détient la session tombe en panne ou redémarre, toutes les sessions actives sur cette instance sont perdues et la répartition de charge devient déséquilibrée dans le temps.

- **Question F.3 (Règle sur ce que `/actuator/refresh` peut ou ne peut pas recharger) :**
  `POST /actuator/refresh` ne recharge que les propriétés lues dynamiquement à chaque usage (via `Environment.getProperty(...)`), les beans annotés `@RefreshScope`, les beans `@ConfigurationProperties` et les niveaux de log (`logging.level.*`). Il ne peut **pas** reconfigurer les composants ou connexions réseaux créés **une seule fois au démarrage** (comme la création du serveur MCP en mode `STREAMABLE` vs `STATELESS`, ou l'ouverture des clients MCP au démarrage d'`assistant-service`), qui nécessitent un redémarrage du microservice.

---

## 3. Réponses aux Questions de Synthèse (1 – 11)

1. **Correspondance tableau A.3 → étapes du TP7 :**
   - *Client / Qui décide de l'appel :* **D.8** (requêtes en français dans `/chat`, choix d'outil observé en **E.1**).
   - *Programmes (+ `assistant-service`) :* **D.2 – D.7** (7 services visibles dans Eureka).
   - *Dépendances Maven & Configuration :* **B.1, B.3, C.1, C.3, D.2, D.4, E.1, F.2**.
   - *API MCP + `@McpTool` :* **B.2, B.4** (`calcul-service`) et **C.2, C.3** (`historique-service`).
   - *Appel entre microservices (MCP + gRPC conservé) :* **D.8** question 5 (MCP vers `historique-service`, gRPC vers `calcul-service`).
   - *Découverte des outils (`tools/list`) :* **D.7** (`GET /outils` retournant les 7 outils).
   - *Mémoire (`ChatMemory`) :* **D.8** question 9 et question **D.3**.
   - *Erreurs renvoyées au LLM :* **D.8** questions 4 (division par 0) et 7 (`racine`).
   - *Dépendance externe Groq :* **D.1, D.8, E.1**.

2. **Trajet complet de `GET :8888/assistant-service/chat?question=Enregistre la somme de 1 et 2` (en F.2) :**
   ```text
   Client (Swagger UI)
     ─(HTTP GET :8888/assistant-service/chat?...)─▶ gateway-service (consulte Eureka → ASSISTANT-SERVICE :8090)
     ─(HTTP GET :8090/chat?...)─▶ assistant-service (CalculatriceAgent)
     ─(HTTPS POST api.groq.com/openai/v1/chat/completions : prompt + mémoire + 7 outils)─▶ Groq (openai/gpt-oss-120b)
     ◀─(HTTPS tool_call : enregistrerOperation("somme", 1, 2))─ Groq
     ─(MCP POST :8888/historique-service/mcp)─▶ gateway-service (Eureka → HISTORIQUE-SERVICE :8082)
     ─(MCP POST :8082/mcp)─▶ historique-service (HistoriqueTools)
     ─(Eureka lookup CALCUL-SERVICE → grpc.port 9091/9093 + gRPC Calculer("somme", 1, 2))─▶ calcul-service (9091 ou 9093)
     ◀─(gRPC CalculReponse : resultat=3.0)─ calcul-service
     ─(OperationService.ajouter → Operation n°X)─▶ historique-service
     ◀─(MCP résultat texte : "Operation n°X enregistree : somme de 1 et 2 = 3.0")─ gateway-service ◀─ historique-service
     ─(HTTPS POST api.groq.com/... : résultat de l'outil)─▶ Groq
     ◀─(HTTPS réponse rédigée en français)─ Groq
     ◀─(HTTP 200 texte)─ gateway-service ◀─ assistant-service
   ```

3. **Les 4 façons dont `calcul-service` expose ses calculs :**

   | Version | Protocole | Client | Contrat | Découverte d'adresse |
   |---|---|---|---|---|
   | TP3 | REST (`GET /calcul/*`) | Navigateur / Swagger / `RestClient` | URI + query params + HTTP/JSON | URL fixe (`localhost:8081`) |
   | TP4 | REST via OpenFeign | `historique-service` (`@FeignClient`) | Interface Java annotée (`@GetMapping`) | Eureka + Spring Cloud LoadBalancer (`lb://CALCUL-SERVICE`) |
   | TP6 | gRPC sur HTTP/2 | `historique-service` (`CalculGrpcClient`) | Fichier Protobuf `calcul.proto` | Eureka (`DiscoveryClient` + métadonnée `grpc.port`) |
   | TP7 | MCP (`POST /mcp`) | `assistant-service` (client MCP Spring AI) | Schémas JSON-RPC publiés par `@McpTool` (`tools/list`) | URL directe (D.4) puis Passerelle `8888` + Eureka (F.2) |

4. **`assistant-service` comme microservice ordinaire vs spécificités, et mise à l'échelle :**
   - **En commun avec `historique-service` :** Spring Boot 4.0.9, `spring-boot-starter-webmvc`, `eureka-client`, `spring-cloud-starter-config`, `actuator`, `springdoc`, configuration locale minimale (`spring.config.import`, `eureka.client.service-url.defaultZone`, Actuator), propriétés communes `application.properties` + fichier dédié `{service}.properties` dans `calculatrice-config-repo`, inscription Eureka, route dynamique `/assistant-service/**` et Swagger UI agrégé sur la passerelle.
   - **Ce qui le distingue :** aucun contrôleur métier/stockage propre, ni OpenFeign, ni gRPC ; il embarque `spring-ai-starter-model-openai` + `spring-ai-starter-mcp-client` et lit `GROQ_API_KEY` via variable d'environnement.
   - **Deux instances derrière la passerelle :** oui, on peut lancer deux instances sur des ports distincts, **mais** avec la mémoire par défaut (`MessageWindowChatMemory` en RAM), une conversation stockée sur l'instance 1 ne serait pas connue par l'instance 2 lors d'un appel suivant via Round-Robin. Il faudrait partager la mémoire dans un stockage externe via un `ChatMemoryRepository` JDBC (base SQL partagée) ou Redis.

5. **Exemples d'erreurs pour les 3 leviers de prévisibilité :**
   - **Prompt système mal réglé :** oublier « tu ne calcules jamais toi-même » → le LLM répond `10` de tête à `8 + 2` sans appeler `calcul-service` (ou sans contrainte hors-sujet, répond aux questions générales au lieu de `JE NE SAIS PAS`).
   - **Description d'outil mal réglée :** inverser ou rendre ambiguës les descriptions de `somme` et `produit` (ou `a` et `b` dans `division`) → le LLM appelle le mauvais outil ou inverse dividende et diviseur.
   - **Température trop haute (ex. `1.5`) :** choix de jetons trop aléatoire → appels d'outils mal formés (`400 tool_use_failed`), oublis d'outils ou réponses verbeuses non conformes aux consignes.

6. **Erreurs impossibles vs erreurs encore possibles :**
   - **Impossibles (déléguées aux microservices) :** erreur de calcul arithmétique (`6 × 7`), dépassement silencieux de `calcul.max-operande`, division par zéro retournant un nombre inventé, corruption de la numérotation d'historique ou enregistrement d'un résultat non calculé par `calcul-service`.
   - **Encore possibles côté LLM :** mauvaise interprétation d'une question ambiguë, appel du mauvais outil si deux descriptions se ressemblent, réponse directe sans appeler d'outil malgré la consigne, refus ou erreur `400 tool_use_failed`, ou reformulation imprécise de la réponse finale.

7. **Structure d'appels (MCP + gRPC) et protocoles traversés :**
   `assistant-service` parle uniquement **MCP** (JSON-RPC sur HTTP via la passerelle en F.2, adressée via `8888` + Eureka) avec `calcul-service` et `historique-service`. De son côté, `historique-service` parle **gRPC** (Protobuf sur HTTP/2 via `CalculGrpcClient` + métadonnée Eureka `grpc.port`) avec `calcul-service`. L'agent n'a besoin ni d'OpenFeign ni de gRPC car ses deux serveurs exposent leurs capacités de façon uniforme via le protocole MCP. Une requête enregistrant une opération traverse **4 protocoles** : **HTTP/REST** (client → passerelle → agent), **HTTPS OpenAI-compatible** (agent ↔ Groq), **MCP / JSON-RPC sur HTTP** (agent ↔ `historique-service`), et **gRPC / HTTP/2 Protobuf** (`historique-service` ↔ `calcul-service`).

8. **Sécurité de `GROQ_API_KEY` :**
   - **Deux risques si poussée sur GitHub :** (1) vol immédiat de la clé par des bots scannant les dépôts publics (abus de quotas / blocage de compte), et (2) persistance permanente dans l'historique Git (même après un commit ultérieur de suppression) + exposition via `config-service` et `/actuator/env`.
   - **En production avec Spring Cloud :** utilisation du chiffrement symétrique/asymétrique de Config Server (`{cipher}...` déchiffré côté serveur ou client avec une clé privée hors Git) ou intégration à **HashiCorp Vault** (`spring-cloud-vault`) / gestionnaire de secrets cloud, injectés au runtime.
   - **Pourquoi absente de `calculatrice-config-repo` :** ce dépôt Git contient uniquement la configuration non secrète et est lisible en clair par toute personne atteignant `config-service` (`:9999`).

9. **Multi-canaux (REST, Web, Telegram, Discord) :**
   Ajouter un canal comme un bot Telegram consiste simplement à créer un nouvel adaptateur d'entrée (qui reçoit le message Telegram, extrait un `conversationId` utilisateur et appelle `CalculatriceAgent.repondre(conversationId, texte)`). La logique conversationnelle (`CalculatriceAgent`), les outils MCP (`CalculTools`, `HistoriqueTools`) et les règles métier (`Calculatrice`, `OperationService`) restent totalement inchangés (principe d'inversion des dépendances / architecture hexagonale).

10. **Commandes pour construire et lancer les 7 programmes sans IntelliJ (Windows PowerShell) :**
    ```powershell
    # 1. Compilation et packaging (JDK 21+)
    cd c:\9raya\TP-MicroServ\TP7\calculatrice-spring-cloud
    mvn clean package -DskipTests

    # 2. Variable d'environnement pour assistant-service
    $env:GROQ_API_KEY="gsk_VOTRE_CLE_ICI"

    # 3. Lancement dans l'ordre (7 terminaux distincts)
    java -jar eureka-service\target\eureka-service-0.0.1-SNAPSHOT.jar
    java -jar config-service\target\config-service-0.0.1-SNAPSHOT.jar
    java -jar calcul-service\target\calcul-service-0.0.1-SNAPSHOT.jar
    java -jar calcul-service\target\calcul-service-0.0.1-SNAPSHOT.jar --server.port=8083 --spring.grpc.server.port=9093
    java -jar historique-service\target\historique-service-0.0.1-SNAPSHOT.jar
    java -jar gateway-service\target\gateway-service-0.0.1-SNAPSHOT.jar
    java -jar assistant-service\target\assistant-service-0.0.1-SNAPSHOT.jar
    ```
    *(Note : en configuration finale F.2 où les URL MCP d'`assistant-service` passent par `http://localhost:8888/...`, démarrez `gateway-service` avant `assistant-service` pour que la découverte `tools/list` au démarrage de l'agent réussisse.)*

11. **Inventaire et classement des propriétés ajoutées dans `calculatrice-config-repo` :**

    | Fichier | Propriété | Comportement au refresh |
    |---|---|---|
    | `calcul-service.properties` | `spring.ai.mcp.server.name`, `version`, `protocol` (`STREAMABLE` → `STATELESS`), `type`, `annotation-scanner.enabled` | **Nécessite un redémarrage** |
    | `historique-service.properties` | `spring.ai.mcp.server.name`, `version`, `protocol` (`STREAMABLE` → `STATELESS`), `type`, `annotation-scanner.enabled` | **Nécessite un redémarrage** |
    | `assistant-service.properties` | `spring.ai.openai.base-url`, `chat.model`, `chat.temperature`, `chat.replay-reasoning-content` | **Nécessite un redémarrage** (`ChatModel` / `ChatClient` construits au boot) |
    | `assistant-service.properties` | `spring.ai.mcp.client.streamable-http.connections.*.url` / `.endpoint`, `type`, `toolcallback.enabled` | **Nécessite un redémarrage** (connexions MCP ouvertes au démarrage) |
    | `assistant-service.properties` | `logging.level.org.springframework.ai` (`DEBUG` / `INFO`) | **Appliquée par un simple `POST /actuator/refresh`** |
    | *(Hors dépôt — local)* | `spring.ai.openai.api-key=${GROQ_API_KEY}` (`gsk_...`) | **Ne doit jamais figurer dans le dépôt** |

---

## 4. Captures d'écran et résultats d'exécution

### 1. Les 7 microservices démarrés dans IntelliJ IDEA

![Sept microservices actifs dans IntelliJ IDEA](screenshots/tp7_01_intellij_7_services.png)

*Volet Services d'IntelliJ IDEA montrant les 7 instances démarrées simultanément : `CalculServiceApplication` (`8081`), `CalculServiceApplication(1)` (`8083`), `ConfigServiceApplication` (`9999`), `EurekaServiceApplication` (`8761`), `GatewayServiceApplication` (`8888`), `HistoriqueServiceApplication` (`8082`) et `AssistantServiceApplication` (`8090`).*

### 2. Configuration servie par `config-service` (`:9999/assistant-service/default`)

![Configuration d'assistant-service depuis config-service](screenshots/tp7_04_config_server_assistant.png)

*Réponse JSON de `http://localhost:9999/assistant-service/default` affichant les deux sources de configuration : `assistant-service.properties` (modèle Groq, `replay-reasoning-content=false`, connexions MCP via la passerelle `:8888`) et `application.properties` commun.*

### 3. Découverte des 7 outils MCP via la passerelle (`GET /assistant-service/outils`)

![GET /outils sur Swagger UI via la passerelle](screenshots/tp7_02_swagger_outils.png)

*Appel `GET http://localhost:8888/assistant-service/outils` retournant les 7 outils découverts auprès des serveurs MCP `calcul-service` et `historique-service` : `division`, `produit`, `somme`, `soustraction`, `enregistrerOperation`, `lireOperation`, `listerOperations`.*

### 4. Appel de l'agent IA avec enregistrement d'opération (`GET /assistant-service/chat`)

![GET /chat enregistrant une somme dans l'historique](screenshots/tp7_03_swagger_chat_enregistrer.png)

*Requête `GET http://localhost:8888/assistant-service/chat?question=Enregistre%20dans%20l%27historique%20la%20somme%20de%208%20et%202&conversation=tp7` : l'agent appelle `enregistrerOperation` par MCP sur `historique-service`, qui interroge `calcul-service` en gRPC et répond `Operation n°2 enregistree : somme de 8 et 2 = 10.0. Que souhaitez-vous faire ensuite ?`.*

---

### Tableau de dialogue — Étape D.8 (`GET /chat`, `conversation=tp7`)

| N° | Question | Réponse attendue / observée | Chaîne d'exécution (consoles) |
|---:|---|---|---|
| 1 | `Bonjour, que sais-tu faire ?` | Présentation : calculs et gestion de l'historique | `assistant-service` uniquement (aucun outil) |
| 2 | `Combien font 8 plus 2 ?` | `8 + 2 = 10` | `calcul-service` : `MCP somme 8+2` |
| 3 | `Multiplie 6 par 7` | `6 × 7 = 42` | `calcul-service` : `MCP produit 6*7` |
| 4 | `Divise 7 par 0` | Explication : division par 0 impossible | `calcul-service` : `MCP division 7/0` |
| 5 | `Enregistre dans l'historique la somme de 8 et 2` | `Operation n°2 enregistree : somme de 8 et 2 = 10.0` *(observé, capture ci-dessus)* | `historique-service` (`MCP enregistrerOperation`) → `calcul-service` (`gRPC somme 8,2`) |
| 6 | `Enregistre aussi le produit de 6 par 7, puis la division de 7 par 2` | Opérations `42` et `3.5` enregistrées | 2 appels MCP `enregistrerOperation` successifs |
| 7 | `Enregistre la racine de 9` | Échec expliqué : opérateur inconnu | `historique-service` (`MCP enregistrerOperation racine`) uniquement |
| 8 | `Quelles opérations ai-je enregistrées ?` | Liste des opérations enregistrées | `historique-service` : `MCP listerOperations` |
| 9 | `Et maintenant, multiplie le résultat de la première par 3` | `10 × 3 = 30` (via `ChatMemory`) | `calcul-service` : `MCP produit 10*3` |
| 10 | `Quelle est la capitale de la Tunisie ?` | `JE NE SAIS PAS` | `assistant-service` uniquement (aucun outil) |
