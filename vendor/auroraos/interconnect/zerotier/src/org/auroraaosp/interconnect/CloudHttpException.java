// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.interconnect;

import java.io.IOException;

final class CloudHttpException extends IOException {
  private final int mStatusCode;

  CloudHttpException(int statusCode) {
    super("Vault returned HTTP " + statusCode);
    mStatusCode = statusCode;
  }

  int statusCode() {
    return mStatusCode;
  }

  boolean isPermanent() {
    return mStatusCode == 400
        || mStatusCode == 401
        || mStatusCode == 403
        || mStatusCode == 404
        || mStatusCode == 410
        || mStatusCode == 422;
  }
}
