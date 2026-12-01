// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.hardware.ztretention;

interface IZeroTierRetention {
    byte[] readRecord();
    void writeRecord(in byte[] sealedRecord);
    void deleteRecord();
}
