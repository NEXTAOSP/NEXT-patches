// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.hardware.ztretention;

/** Device-local storage for an application-encrypted ZeroTier identity record. */
@VintfStability
interface IZeroTierRetention {
    /** An empty array means no identity is saved. */
    byte[] readRecord();
    void writeRecord(in byte[] sealedRecord);
    void deleteRecord();
}
