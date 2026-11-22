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
static const uint8_t PIN_MOTOR = 23;
static const uint8_t PIN_HALL  = 14;

static const uint8_t CH_R = 0;
static const uint8_t CH_G = 1;
static const uint8_t CH_B = 2;
static const uint8_t CH_MOTOR = 4;

static const uint32_t LED_FREQ = 5000;
static const uint8_t LED_BITS = 8;

static const uint8_t LIGHT_R = 255;
static const uint8_t LIGHT_G = 110;
static const uint8_t LIGHT_B = 20;

static const uint32_t MOTOR_FREQ = 20000;
static const uint8_t MOTOR_BITS = 10;
static const uint32_t MOTOR_DUTY_MAX = (1 << MOTOR_BITS) - 1;

static const bool CLOSED_LOOP = true;
static const bool STALL_PROTECTION = true;
static const bool LOG_RPM = true;

static const uint8_t HALL_PULSES_PER_REV = 2;
static const uint32_t HALL_MIN_PULSE_US = 1000;

static const float DUTY_MIN = 0.25f;
static const float DUTY_START = 0.40f;
static const uint32_t KICK_MS = 150;

static const float RPM_MIN_TARGET = 800.0f;
static const float RPM_MAX_TARGET = 2800.0f;

static const float PID_KP = 1.0f;
static const float PID_KI = 1.0f;
static const float PID_KD = 1.0f;
static const float PID_OUT_MAX = 255.0f;
static const float PID_OUT_MIN = DUTY_MIN * PID_OUT_MAX;

static const uint32_t PID_PERIOD_MS = 100;
static const uint32_t STALL_MS = 1500;

NimBLECharacteristic* speedChar = nullptr;
NimBLECharacteristic* lightChar = nullptr;
NimBLECharacteristic* colorChar = nullptr;
volatile uint8_t currentSpeed = 0;
bool lightOn = false;
uint8_t lightR = LIGHT_R;
uint8_t lightG = LIGHT_G;
uint8_t lightB = LIGHT_B;

volatile uint32_t pulseCount = 0;
volatile uint32_t lastPulseUs = 0;

bool motorRunning = false;
bool kickDone = false;
uint8_t lastSpeed = 0;
float duty = 0.0f;
float pidIntegral = 0.0f;
float pidPrevError = 0.0f;
bool pidPrimed = false;
float rpm = 0.0f;
uint32_t kickUntilMs = 0;
uint32_t lastMeasureMs = 0;
uint32_t lastPulseMs = 0;
uint32_t prevCount = 0;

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
#endif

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

void IRAM_ATTR onHallPulse() {
  uint32_t now = micros();
  if (now - lastPulseUs < HALL_MIN_PULSE_US) return;
  lastPulseUs = now;
  pulseCount++;
}

void setMotorDuty(float value) {
  value = constrain(value, 0.0f, 1.0f);
  ledSet(PIN_MOTOR, CH_MOTOR, (uint32_t)(value * MOTOR_DUTY_MAX + 0.5f));
}

void initMotor() {
  pinMode(PIN_MOTOR, OUTPUT);
  digitalWrite(PIN_MOTOR, LOW);
  ledInit(PIN_MOTOR, CH_MOTOR, MOTOR_FREQ, MOTOR_BITS);
  setMotorDuty(0.0f);
  pinMode(PIN_HALL, INPUT);
  attachInterrupt(digitalPinToInterrupt(PIN_HALL), onHallPulse, RISING);
}

float openLoopDuty(uint8_t speed) {
  return DUTY_MIN + (1.0f - DUTY_MIN) * (speed - 1) / 99.0f;
}

float targetRpm(uint8_t speed) {
  return RPM_MIN_TARGET + (RPM_MAX_TARGET - RPM_MIN_TARGET) * (speed - 1) / 99.0f;
}

void resetPID(float startOutput) {
  pidIntegral = startOutput;
  pidPrevError = 0.0f;
  pidPrimed = false;
}

float computePID(float input, float setpoint, float kp, float ki, float kd, float dt, float minOut, float maxOut) {
  float err = setpoint - input;
  if (!pidPrimed) {
    pidPrevError = err;
    pidPrimed = true;
  }
  pidIntegral = constrain(pidIntegral + err * dt * ki, minOut, maxOut);
  float d = (err - pidPrevError) / dt;
  pidPrevError = err;
  return constrain(err * kp + pidIntegral + d * kd, minOut, maxOut);
}

void stopMotor() {
  motorRunning = false;
  kickDone = false;
  duty = 0.0f;
  resetPID(0.0f);
  rpm = 0.0f;
  setMotorDuty(0.0f);
}

void startMotor() {
  uint32_t now = millis();
  motorRunning = true;
  kickDone = false;
  duty = CLOSED_LOOP ? DUTY_START : openLoopDuty(currentSpeed);
  resetPID(DUTY_START * PID_OUT_MAX);
  kickUntilMs = now + KICK_MS;
  lastPulseMs = now + KICK_MS;
  setMotorDuty(1.0f);
}

void handleStall() {
  Serial.println("[FAN] нет импульсов датчика Холла, мотор остановлен");
  stopMotor();
  currentSpeed = 0;
  lastSpeed = 0;
  if (speedChar != nullptr) {
    speedChar->setValue((uint8_t)0);
    speedChar->notify();
  }
}

void motorUpdate() {
  uint8_t speed = currentSpeed;
  uint32_t now = millis();

  if (speed != lastSpeed) {
    bool wasStopped = lastSpeed == 0;
    lastSpeed = speed;
    if (speed == 0) {
      stopMotor();
    } else if (wasStopped) {
      startMotor();
    } else if (!CLOSED_LOOP) {
      duty = openLoopDuty(speed);
      if (kickDone) setMotorDuty(duty);
    }
  }

  if (!motorRunning) return;

  if (!kickDone) {
    if ((int32_t)(now - kickUntilMs) < 0) return;
    kickDone = true;
    prevCount = pulseCount;
    lastMeasureMs = now;
    setMotorDuty(duty);
    return;
  }

  uint32_t dt = now - lastMeasureMs;
  if (dt < PID_PERIOD_MS) return;

  uint32_t count = pulseCount;
  uint32_t delta = count - prevCount;
  prevCount = count;
  lastMeasureMs = now;

  rpm = delta * 60000.0f / ((float)HALL_PULSES_PER_REV * dt);
  if (delta > 0) lastPulseMs = now;

  if (STALL_PROTECTION && delta == 0 && (int32_t)(now - lastPulseMs) > (int32_t)STALL_MS) {
    handleStall();
    return;
  }

  if (CLOSED_LOOP) {
    float target = targetRpm(speed);
    float out = computePID(rpm, target, PID_KP, PID_KI, PID_KD, dt / 1000.0f, PID_OUT_MIN, PID_OUT_MAX);
    duty = out / PID_OUT_MAX;
    setMotorDuty(duty);
    if (LOG_RPM) {
      Serial.printf("[FAN] %4.0f об/мин (цель %4.0f), ШИМ %3.0f%%\n", rpm, target, duty * 100.0f);
    }
  } else if (LOG_RPM) {
    Serial.printf("[FAN] %4.0f об/мин, ШИМ %3.0f%%\n", rpm, duty * 100.0f);
  }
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
  Serial.begin(115200);
  delay(500);

  initMotor();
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
