import argparse
import json
import time

from sqlalchemy.exc import SQLAlchemyError

from .core.central_config import CentralConfig
from .database import SessionLocal, initialize_database
from .services.central_client import CentralClient
from .services.central_sync import CentralSynchronizer


def main() -> None:
    parser = argparse.ArgumentParser(description="Sincronizar pendientes del nodo hacia la central configurada")
    parser.add_argument("--once", action="store_true", help="Procesar como máximo un lote y terminar")
    args = parser.parse_args()
    try:
        config = CentralConfig.from_env()
    except ValueError as error:
        parser.error(str(error))
    initialize_database()
    client = CentralClient(config)
    worker = CentralSynchronizer(SessionLocal, client)
    try:
        while True:
            try:
                run = worker.run_once()
                print(json.dumps(run.as_dict()), flush=True)
                draining = run.claimed > 0 and (run.delivered > 0 or run.rejected > 0)
            except SQLAlchemyError:
                print("Error de almacenamiento; los pendientes se conservan", flush=True)
                if args.once:
                    raise SystemExit(1) from None
                draining = False
            if args.once:
                break
            if not draining:
                time.sleep(5)
    except KeyboardInterrupt:
        pass
    finally:
        client.close()


if __name__ == "__main__":
    main()
