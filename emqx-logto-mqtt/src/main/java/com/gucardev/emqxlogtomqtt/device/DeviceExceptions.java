package com.gucardev.emqxlogtomqtt.device;

public final class DeviceExceptions {

    private DeviceExceptions() {
    }

    public static class DeviceAlreadyExistsException extends RuntimeException {
        public DeviceAlreadyExistsException(String clientId) {
            super("Device already exists: " + clientId);
        }
    }

    public static class DeviceNotFoundException extends RuntimeException {
        public DeviceNotFoundException(String clientId) {
            super("Device not found: " + clientId);
        }
    }

    public static class InvalidDeviceIdException extends RuntimeException {
        public InvalidDeviceIdException(String clientId) {
            super("Invalid device id (3-64 characters of letters, digits, '.', '_', '-'): " + clientId);
        }
    }
}
