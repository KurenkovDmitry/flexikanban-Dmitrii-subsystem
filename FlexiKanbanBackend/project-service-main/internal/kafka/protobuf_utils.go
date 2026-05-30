package kafka

import (
	"google.golang.org/protobuf/proto"
)

// SerializeProto serializes a protobuf message to []byte
func SerializeProto(msg proto.Message) ([]byte, error) {
	return proto.Marshal(msg)
}

// DeserializeProto deserializes []byte into a protobuf message
func DeserializeProto(data []byte, msg proto.Message) error {
	return proto.Unmarshal(data, msg)
}
