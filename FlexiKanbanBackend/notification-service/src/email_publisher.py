from __future__ import annotations

import logging
from typing import Optional

from confluent_kafka import SerializingProducer
from confluent_kafka.schema_registry import SchemaRegistryClient
from confluent_kafka.schema_registry.protobuf import ProtobufSerializer
from confluent_kafka.serialization import StringSerializer

from .proto.email_pb2 import EmailPayload2

logger = logging.getLogger("notification_service.email_publisher")


class EmailKafkaPublisher:
    def __init__(
        self,
        bootstrap_servers: str,
        schema_registry_url: str,
        topic: str,
        retries: int = 100,
        delivery_timeout_ms: int = 120000,
        request_timeout_ms: int = 30000,
        linger_ms: int = 5,
        batch_size: int = 32768,
        max_request_size: int = 1048576,
        retry_backoff_ms: int = 500,
    ) -> None:
        self._topic = topic
        sr_client = SchemaRegistryClient({"url": schema_registry_url})
        value_serializer = ProtobufSerializer(
            EmailPayload2,
            sr_client,
            {"use.deprecated.format": False},
        )
        self._producer = SerializingProducer(
            {
                "bootstrap.servers": bootstrap_servers,
                "key.serializer": StringSerializer("utf_8"),
                "value.serializer": value_serializer,
                "acks": "all",
                "enable.idempotence": True,
                "retries": retries,
                "delivery.timeout.ms": delivery_timeout_ms,
                "request.timeout.ms": request_timeout_ms,
                "linger.ms": linger_ms,
                "batch.size": batch_size,
                "retry.backoff.ms": retry_backoff_ms,
                "max.in.flight.requests.per.connection": 5,
                "compression.type": "lz4",
                "message.max.bytes": max_request_size,
                "queue.buffering.max.kbytes": 2048,
            }
        )

    def publish(self, to: str, subject: str, body: str, key: Optional[str] = None) -> None:
        payload = EmailPayload2(to=to, subject=subject, body=body)

        delivery_error: list[Exception] = []

        def _delivery_callback(err, msg) -> None:  # noqa: ANN001
            if err is not None:
                delivery_error.append(err)
                return
            logger.debug(
                "email notification delivered topic=%s partition=%s offset=%s",
                msg.topic(),
                msg.partition(),
                msg.offset(),
            )

        self._producer.produce(
            topic=self._topic,
            key=key,
            value=payload,
            on_delivery=_delivery_callback,
        )
        self._producer.poll(0)
        self._producer.flush(10)

        if delivery_error:
            raise RuntimeError(f"kafka delivery failed: {delivery_error[0]}")

    def close(self) -> None:
        if self._producer is not None:
            self._producer.flush(5)
