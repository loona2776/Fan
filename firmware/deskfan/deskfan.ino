#include <NimBLEDevice.h>

static const char* SERVICE_UUID = "7a1f0001-3c2e-4b6a-9d1e-5f0a8c4d2e10";
static const char* SPEED_UUID   = "7a1f0002-3c2e-4b6a-9d1e-5f0a8c4d2e10";
static const char* LIGHT_UUID   = "7a1f0003-3c2e-4b6a-9d1e-5f0a8c4d2e10";
static const char* COLOR_UUID   = "7a1f0004-3c2e-4b6a-9d1e-5f0a8c4d2e10";

static const bool RESET_ON_CONNECT = false;
static const bool RESET_ON_DISCONNECT = false;

static const uint8_t PIN_LED_R = 19;
static const uint8_t PIN_LED_G = 18;
static const uint8_t PIN_LED_B = 21;

static const uint8_t CH_R = 0;
static const uint8_t CH_G = 1;
static const uint8_t CH_B = 2;

static const uint32_t LED_FREQ = 5000;
static const uint8_t LED_BITS = 8;

static const uint8_t LIGHT_R = 255;
static const uint8_t LIGHT_G = 110;
static const uint8_t LIGHT_B = 20;

static const float RPM_MIN_TARGET = 50.51f;
static const float RPM_MAX_TARGET = 1000.0f;

NimBLECharacteristic* speedChar = nullptr;
NimBLECharacteristic* lightChar = nullptr;
NimBLECharacteristic* colorChar = nullptr;
volatile uint8_t currentSpeed = 0;
uint8_t lastSpeed = 0;
bool lightOn = false;
uint8_t lightR = LIGHT_R;
uint8_t lightG = LIGHT_G;
uint8_t lightB = LIGHT_B;

#if ESP_ARDUINO_VERSION_MAJOR >= 3
void ledInit(uint8_t pin, uint8_t channel, uint32_t freq, uint8_t bits) {
  ledcAttach(pin, freq, bits);
}
void ledSet(uint8_t pin, uint8_t channel, uint32_t duty) {
  ledcWrite(pin, duty);
}
#else
void ledInit(uint8_t pin, uint8_t channel, uint32_t freq, uint8_t bits) {
  ledcSetup(channel, freq, bits);
  ledcAttachPin(pin, channel);
}
void ledSet(uint8_t pin, uint8_t channel, uint32_t duty) {
  ledcWrite(channel, duty);
}
void analogWrite(uint8_t pin, int value) {
  static bool attached = false;
  if (!attached) {
    ledcSetup(4, 1000, 8);
    ledcAttachPin(pin, 4);
    attached = true;
  }
  ledcWrite(4, value);
}
#endif

int koef(int RPM) {
  if (RPM <= 75)
  {
    return 259;
  }
  else if (RPM <= 150)
  {
    return 158;
  }
  else if (RPM <= 250)
  {
    return 488;
  }
  else if (RPM <= 350)
  {
    return 1003;
  }
  else if (RPM <= 450)
  {
    return 1007;
  }
  else if (RPM <= 550)
  {
    return 274;
  }
  else if (RPM <= 650)
  {
    return 380;
  }
  else
  {
    return 1000;
  }
}
const int outputPin = 23;
const int hallPin = 14;

const float t_d = 0.1;

const int minimum = 0;
const int maximum = 255;
int zeroRPM = 51;
int targetRPM = 60;
float targetRPC = (targetRPM*t_d)/60;

int m_c = 4;

float k_p = koef(targetRPM);
const float k_i = 3.2;
const float k_d = 1.6;

volatile unsigned int pulseCount = 0;
unsigned long lastTime = 0;
float currentRPC = 0;

const float pulsesToRPC = 0.1 / t_d; 

void regulatorSetup() {
  pinMode(outputPin, OUTPUT);
  pinMode(hallPin, INPUT);
  Serial.begin(115200);
  
  attachInterrupt(digitalPinToInterrupt(hallPin), countPulse, RISING);    
}

void regulatorLoop() {
  unsigned long now = millis();
  if (now - lastTime >= t_d*1000) {
    noInterrupts();
    unsigned int count = pulseCount;
    pulseCount = 0;
    interrupts();

    currentRPC = count * pulsesToRPC / m_c;    

    int result = computePID(currentRPC, targetRPC, k_p, k_i, k_d, t_d, minimum, maximum);

    if (result < 18){
      result = 18;
    }

    analogWrite(outputPin, result);

    lastTime = now;
    
    Serial.print("RPC: "); Serial.print(currentRPC*600);
    Serial.print(" Target: "); Serial.print(targetRPC*600);
    Serial.print(" PWM: "); Serial.println(result);
  }
}

void countPulse() {
  pulseCount++;
}

int computePID(float input, float setpoint, float kp, float ki, float kd, float dt, int minOut, int maxOut) {
  float err = setpoint - input;
  static float integral = 0, prevErr = 0;
  integral = constrain(integral + err * dt * ki, minOut, maxOut);
  float D = (err - prevErr) / dt;
  prevErr = err;
  return constrain(err * kp + integral + D * kd, minOut, maxOut);
}

void setTargetSpeed(uint8_t speed) {
  targetRPM = (int)((RPM_MAX_TARGET-RPM_MIN_TARGET) * speed / 100.0f + RPM_MIN_TARGET);
  targetRPC = (targetRPM*t_d)/60;
  k_p = koef(targetRPM);
}

void motorUpdate() {
  uint8_t speed = currentSpeed;

  if (speed != lastSpeed) {
    bool wasStopped = lastSpeed == 0;
    lastSpeed = speed;
    if (speed == 0) {
      analogWrite(outputPin, 0);
    } else {
      setTargetSpeed(speed);
      if (wasStopped) {
        noInterrupts();
        pulseCount = 0;
        interrupts();
        lastTime = millis();
      }
    }
  }

  if (speed > 0) regulatorLoop();
}

void setRgb(uint8_t r, uint8_t g, uint8_t b) {
  ledSet(PIN_LED_R, CH_R, r);
  ledSet(PIN_LED_G, CH_G, g);
  ledSet(PIN_LED_B, CH_B, b);
}

void initLight() {
  ledInit(PIN_LED_R, CH_R, LED_FREQ, LED_BITS);
  ledInit(PIN_LED_G, CH_G, LED_FREQ, LED_BITS);
  ledInit(PIN_LED_B, CH_B, LED_FREQ, LED_BITS);
  setRgb(0, 0, 0);
}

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
  if (on) setRgb(lightR, lightG, lightB);
  else setRgb(0, 0, 0);
  Serial.printf("[LIGHT] %s\n", on ? "ON" : "OFF");
}

void applyColor(uint8_t r, uint8_t g, uint8_t b) {
  lightR = r;
  lightG = g;
  lightB = b;
  if (lightOn) setRgb(r, g, b);
  Serial.printf("[LIGHT] цвет #%02X%02X%02X\n", r, g, b);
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

class ColorCallbacks : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& connInfo) override {
    NimBLEAttValue value = characteristic->getValue();
    if (value.size() < 3) return;
    const uint8_t* d = value.data();
    applyColor(d[0], d[1], d[2]);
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
  regulatorSetup();
  delay(500);

  analogWrite(outputPin, 0);
  initLight();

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
  speedChar->setValue((uint8_t)currentSpeed);
  speedChar->setCallbacks(new SpeedCallbacks());

  lightChar = service->createCharacteristic(
      LIGHT_UUID,
      NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR);
  lightChar->setValue((uint8_t)0);
  lightChar->setCallbacks(new LightCallbacks());

  colorChar = service->createCharacteristic(
      COLOR_UUID,
      NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR);
  const uint8_t initialColor[3] = {lightR, lightG, lightB};
  colorChar->setValue(initialColor, 3);
  colorChar->setCallbacks(new ColorCallbacks());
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
      if (line.equalsIgnoreCase("light")) {
        setLightAndPublish(!lightOn);
      } else {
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
  }
  motorUpdate();
  delay(10);
}
