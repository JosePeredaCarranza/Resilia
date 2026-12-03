FROM python:3.13-slim
WORKDIR /resilia
COPY nodo-unmsm/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY nodo-unmsm/app ./nodo-unmsm/app
COPY docs/protocols/resilia-packet-v1.schema.json ./docs/protocols/
COPY servidor-externo/central.py .
ENV PYTHONPATH=/resilia/nodo-unmsm
EXPOSE 8000
CMD ["uvicorn", "central:from_environment", "--factory", "--host", "0.0.0.0", "--port", "8000"]
