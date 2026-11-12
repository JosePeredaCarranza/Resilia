FROM python:3.12-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /workspace/nodo-unmsm

COPY nodo-unmsm/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt \
    && useradd --system --create-home resilia

COPY nodo-unmsm/app ./app
COPY docs/protocols/resilia-packet-v1.schema.json /workspace/docs/protocols/
USER resilia

EXPOSE 8000
CMD ["python", "-m", "uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
