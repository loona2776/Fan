#include <NimBLEDevice.h>

static const char* SERVICE_UUID = "7a1f0001-3c2e-4b6a-9d1e-5f0a8c4d2e10";
static const char* SPEED_UUID   = "7a1f0002-3c2e-4b6a-9d1e-5f0a8c4d2e10";
static const char* LIGHT_UUID   = "7a1f0003-3c2e-4b6a-9d1e-5f0a8c4d2e10";

static const bool RESET_ON_CONNECT = false;
static const bool RESET_ON_DISCONNECT = false;

NimBLECharacteristic* speedChar = nullptr;
NimBLECharacteristic* lightChar = nullptr;
uint8_t currentSpeed = 0;
bool lightOn = false;

void applySpeed(uint8_t speed) {
  currentSpeed = speed;
  Serial.printf("[FAN] speed = %3u%%  (%s)\n", speed, speed > 0 ? "ON" : "OFF");
}

void setSpeedAndPublish(uint8_t speed) {
  applySpeed(speed);
  if (speedChar != nullptr) speedChar->setValue(speed);
}

void applyLight(bool on) {
  lightOn = on;
  Serial.printf("[LIGHT] %s\n", on ? "ON" : "OFF");
}

void setLightAndPublish(bool on) {
  applyLight(on);
  if (lightChar != nullptr) lightChar->setValue((uint8_t)(on ? 1 : 0));
}

class SpeedCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& connInfo) override {
    NimBLEAttValue value = characteristic->getValue();
    if (value.size() == 0) return;
    uint8_t speed = value.data()[0];
    if (speed > 100) {
      speed = 100;
      characteristic->setValue(speed);
    }
    applySpeed(speed);
  }
};

class LightCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& connInfo) override {
    NimBLEAttValue value = characteristic->getValue();
    if (value.size() == 0) return;
    bool on = value.data()[0] != 0;
    characteristic->setValue((uint8_t)(on ? 1 : 0));
    applyLight(on);
  }
};

class ServerCallbacks : public NimBLEServerCallbacks {
  void onConnect(NimBLEServer* server, NimBLEConnInfo& connInfo) override {
    Serial.printf("[BLE] подключено: %s\n", connInfo.getAddress().toString().c_str());
    if (RESET_ON_CONNECT) {
      setSpeedAndPublish(0);
      setLightAndPublish(false);
    }
    server->updateConnParams(connInfo.getConnHandle(), 12, 24, 0, 300);
  }

  void onDisconnect(NimBLEServer* server, NimBLEConnInfo& connInfo, int reason) override {
    Serial.printf("[BLE] отключено (причина %d), скорость %u%%, подсветка %s\n",
                  reason, currentSpeed, lightOn ? "ON" : "OFF");
    if (RESET_ON_DISCONNECT) {
      setSpeedAndPublish(0);
      setLightAndPublish(false);
    }
    NimBLEDevice::startAdvertising();
  }
};

void setup() {
  Serial.begin(115200);
  delay(500);

  uint64_t chip = ESP.getEfuseMac();
  char name[20];
  snprintf(name, sizeof(name), "DeskFan-%02X%02X", (uint8_t)(chip >> 32), (uint8_t)(chip >> 40));

  NimBLEDevice::init(name);

  NimBLEServer* server = NimBLEDevice::createServer();
  server->setCallbacks(new ServerCallbacks());

  NimBLEService* service = server->createService(SERVICE_UUID);
  speedChar = service->createCharacteristic(
      SPEED_UUID,
      NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::WRITE |
      NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::NOTIFY);
  speedChar->setValue(currentSpeed);
  speedChar->setCallbacks(new SpeedCallbacks());

  lightChar = service->createCharacteristic(
      LIGHT_UUID,
      NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR);
  lightChar->setValue((uint8_t)0);
  lightChar->setCallbacks(new LightCallbacks());
  service->start();

  NimBLEAdvertising* advertising = NimBLEDevice::getAdvertising();
  advertising->addServiceUUID(SERVICE_UUID);
  advertising->enableScanResponse(true);
  advertising->start();

  Serial.printf("[BLE] устройство \"%s\" ждёт подключения\n", name);
}

void loop() {
  if (Serial.available()) {
    String line = Serial.readStringUntil('\n');
    line.trim();
    if (line.length() > 0) {
      NimBLEServer* srv = NimBLEDevice::getServer();
      if (srv == nullptr || srv->getConnectedCount() == 0) {
        Serial.println("[BLE] нет подключения, значение не применено");
      } else {
        int value = constrain(line.toInt(), 0, 100);
        applySpeed((uint8_t)value);
        speedChar->setValue((uint8_t)value);
        speedChar->notify();
      }
    }
  }
  delay(10);
}
