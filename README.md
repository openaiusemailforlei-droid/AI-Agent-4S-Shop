# AI Agent 4S Shop

Enterprise-oriented 4S dealership AI assistant for pre-sales and after-sales service.

## Stack
Java 21, Spring Boot 3.5.7, Spring MVC, LangGraph4j 1.9.15, Spring AI 1.1.0, MyBatis 3.0.4, PostgreSQL, Redis, Milvus, LlamaParse integration boundary, React + TypeScript, SSE and Resilience4j.

## Start infrastructure
```bash
docker compose up -d
```

## Start backend
```bash
mvn spring-boot:run
```
Backend: http://localhost:8080; health: http://localhost:8080/actuator/health.

## Start frontend
```bash
cd frontend && npm install && npm run dev
```
Frontend: http://localhost:5173.

The initial foundation includes the chat API, LangGraph4j state graph, React workspace and PostgreSQL domain schema. Business mutations remain disabled until IAM, confirmation and idempotency controls are implemented. See docs/architecture.md and docs/implementation-roadmap.md.
