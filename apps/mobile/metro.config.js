// Expo's default Metro config detects the pnpm workspace (SDK 52+) and watches the shared packages.
const { getDefaultConfig } = require('expo/metro-config');

module.exports = getDefaultConfig(__dirname);
