#!/bin/bash

# Script to capture JWT authentication debug logs

echo "========================================"
echo "TunnelWand JWT Authentication Debug Logs"
echo "========================================"
echo ""
echo "Starting logcat with filters for JWT auth flow..."
echo "Press Ctrl+C to stop"
echo ""

# Clear logcat buffer first (optional)
# adb logcat -c

# Filter for our specific log tags and patterns
adb logcat | grep -E "(TokenManager|ConnectToServer|ConnectFromQR|TerminalWS|Auth Interceptor|Paired successfully|Building WebSocket URL|Token available|NO TOKEN)"
