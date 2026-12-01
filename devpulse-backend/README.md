# DevPulse Backend

**DevPulse – Developer Productivity & Code Quality Platform**

## Prerequisites
- Java 17+
- Maven 3.9+
- PostgreSQL 15+

## Database Setup
```sql
CREATE DATABASE devpulse;
```

## Environment Variables
Copy `.env.example` and configure your environment:
- `DB_URL=jdbc:postgresql://localhost:5432/devpulse`
- `DB_USERNAME=postgres`
- `DB_PASSWORD=your_postgres_password`
- `JWT_SECRET=<base64-encoded-256-bit-secret>`
- `CORS_ALLOWED_ORIGINS=http://localhost:3000,http://localhost:5173`

## Run Backend
```bash
mvn spring-boot:run
```

## Run Tests
```bash
mvn test
```
