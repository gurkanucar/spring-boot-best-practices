package com.gucardev.emqxlogtomqtt.mqtt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The last N messages the service received, for GET /api/mqtt/messages. In memory, demo only. */
public class MessageBuffer {

    private final int capacity;
    private final Deque<MqttMessage> messages = new ArrayDeque<>();

    public MessageBuffer(int capacity) {
        this.capacity = capacity;
    }

    public synchronized void add(MqttMessage message) {
        if (messages.size() == capacity) {
            messages.removeFirst();
        }
        messages.addLast(message);
    }

    public synchronized List<MqttMessage> latest() {
        return new ArrayList<>(messages);
    }
}
