package com.opentune

import androidx.core.content.FileProvider

/**
 * LePlay transplant: a distinct provider class for OpenTune's share
 * authority. The manifest merger keys providers by class name, and LePlay
 * already declares androidx.core.content.FileProvider itself (authority
 * .fileprovider), so the two declarations can only coexist if this side
 * uses a subclass under its own name (authority .share, its own paths).
 */
class ShareFileProvider : FileProvider()
