#!/bin/bash

echo "========================================"
echo "TunnelWand - Rebuild and Test Script"
echo "========================================"
echo ""

# Colors
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# Check if we're in the right directory
if [ ! -d "mobile/android" ]; then
    echo -e "${RED}ERROR: Please run this script from the project root!${NC}"
    exit 1
fi

echo "Step 1: Rebuilding Android app..."
echo "=================================="
cd mobile/android/tunnelwand-stream

# Clean old build
echo "Cleaning old build..."
./gradlew clean > /dev/null 2>&1

# Build new APK
echo "Building debug APK (this may take a minute)..."
./gradlew assembleDebug 2>&1 | grep -E "(BUILD|FAILED|error)"

if [ $? -eq 0 ]; then
    echo -e "${GREEN}✅ Build successful!${NC}"
else
    echo -e "${RED}❌ Build failed!${NC}"
    exit 1
fi

echo ""
echo "Step 2: Installing APK on device..."
echo "===================================="

# Check if device is connected
if ! adb devices | grep -q "device$"; then
    echo -e "${RED}❌ No Android device connected!${NC}"
    echo "Please connect your device and enable USB debugging."
    exit 1
fi

echo -e "${GREEN}✅ Device connected${NC}"

# Uninstall old app
echo "Uninstalling old app..."
adb uninstall com.tunnelwand > /dev/null 2>&1

# Install new APK
echo "Installing new APK..."
adb install -r app/build/outputs/apk/debug/app-debug.apk

if [ $? -eq 0 ]; then
    echo -e "${GREEN}✅ App installed successfully!${NC}"
else
    echo -e "${RED}❌ Installation failed!${NC}"
    exit 1
fi

cd ../..

echo ""
echo "Step 3: Starting log capture..."
echo "================================"
echo ""
echo -e "${YELLOW}IMPORTANT:${NC}"
echo "1. On DESKTOP: Make sure the server is running"
echo "2. On DESKTOP: Generate a pairing code"
echo "3. On ANDROID: Open the app"
echo "4. On ANDROID: Enter server URL AND pairing code"
echo "5. On ANDROID: Click Connect"
echo "6. Wait for 'Token saved' in logs below"
echo "7. On ANDROID: Navigate to Terminal screen"
echo ""
echo "Watching logs for JWT authentication flow..."
echo "Press Ctrl+C to stop"
echo ""
echo "========================================"

# Clear logcat
adb logcat -c

# Start capturing relevant logs
adb logcat | grep --color=always -E "(ConnectToServer|ConnectFromQR|TokenManager|TerminalWS|Auth Interceptor|Paired successfully|setToken|getToken|Authorization header|Token available)"
