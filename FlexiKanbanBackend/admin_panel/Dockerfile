FROM node:20-alpine AS frontend-build

WORKDIR /frontend

COPY admin_panel/frontend/package*.json ./
RUN npm install --include=dev

COPY admin_panel/frontend ./
RUN npm run build

FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends tini \
    && rm -rf /var/lib/apt/lists/*

COPY admin_panel/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt

COPY admin_panel ./admin_panel
COPY docs ./docs
COPY README.md ./README.md
COPY --from=frontend-build /frontend/dist ./admin_panel/frontend_dist

EXPOSE 8090
ENTRYPOINT ["tini", "--"]
CMD ["python", "-m", "admin_panel.run"]
