# RAG POC – Restauration Collective

Proof of concept RAG (Retrieval‑Augmented Generation) pour interroger des recettes, contrats et normes HACCP en langage naturel.  
Stack : Java 17 / Spring Boot 3, LangChain4j, Ollama, MySQL, PostgreSQL + pgvector.

## Fonctionnalités
- Ingestion PDF (chunks + embeddings)
- Ingestion MySQL (lignes → embeddings)
- Stockage des embeddings dans pgvector
- API REST `/rag/ask` et `/rag/ask-debug`
- Garde‑fous : score min + overlap mots‑clés + réponse “Information non trouvée”

## Prérequis
- Java 17
- Docker Desktop
- Ollama (local) ou en conteneur
- Maven wrapper (`./mvnw` ou `.\mvnw.cmd`)

## Démarrage (Docker Compose)
1. Lancer tous les services :
```bash
docker compose up -d --build
```

2. Télécharger les modèles **dans le conteneur Ollama** :
```bash
docker exec -it ragpoc-ollama-1 ollama pull llama3.1
docker exec -it ragpoc-ollama-1 ollama pull nomic-embed-text
```

3. Vérifier les logs :
```bash
docker compose logs -f app
```

## Démarrage (Local, sans Docker)
1. Démarrer Ollama localement et télécharger les modèles :
```powershell
ollama pull llama3.1
ollama pull nomic-embed-text
```

2. Lancer l’app :
```powershell
.\mvnw.cmd spring-boot:run
```

## Endpoints
### POST `/rag/ask`
Répond uniquement si la source est pertinente, sinon “Information non trouvée”.

Exemple :
```bash
curl -X POST http://localhost:8080/rag/ask \
  -H "Content-Type: application/json" \
  -d '{"question":"Quelle est la température de réception des produits frais ?"}'
```

### POST `/rag/ask-debug`
Retourne la réponse + les sources récupérées (debug d’ancrage).

```bash
curl -X POST http://localhost:8080/rag/ask-debug \
  -H "Content-Type: application/json" \
  -d '{"question":"Quels sont les allergènes du gratin de courgettes ?"}'
```

## Structure de données
### PDF
- Place un PDF texte (non scanné) dans `src/main/resources/docs/catalogue.pdf`

### MySQL
- Table : `cuisine.aliment`
- Colonnes indexées par défaut : `description`

Exemple de création dans MySQL conteneur :
```bash
docker exec -it ragpoc-mysql-1 mysql -uroot -padmin -e \
"CREATE TABLE cuisine.aliment (id INT PRIMARY KEY AUTO_INCREMENT, description VARCHAR(255));"

docker exec -it ragpoc-mysql-1 mysql -uroot -padmin -e \
"INSERT INTO cuisine.aliment (description) VALUES
('Viande de volaille cuite, riche en protéines'),
('Légumineuses riches en fibres et en fer');"
```

## Configuration
Fichiers principaux :
- `src/main/resources/application.properties` (local)
- `src/main/resources/application-docker.properties` (docker)

Paramètres utiles :
- `rag.pdf-enabled` / `rag.mysql-enabled`
- `rag.min-score` / `rag.answer-min-score`
- `rag.keyword-min-overlap`
- `rag.chunk-size` / `rag.chunk-overlap`
- `rag.embedding-dimension` (par défaut 768)

## Dépannage rapide
- **Model not found** : `ollama pull nomic-embed-text`
- **MySQL table missing** : créer `cuisine.aliment`
- **pgvector non dispo** : vérifier conteneur `ragpoc-pgvector-1`

## Roadmap possible
- Ajout d’un endpoint `/rag/reindex`
- Indexation multi‑PDF
- Hybrid retrieval (BM25 + embeddings)
- Vector store externe (Qdrant, Pinecone)
