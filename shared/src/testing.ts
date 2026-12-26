import { deviceKey, devicePseudonym, type DeviceKey, type DevicePseudonym } from "./fields.js";

/**
 * Device keys and the pseudonyms they publish as, from sha256sum. The Worker (WebCrypto)
 * and the scoring CLI (node:crypto) each derive pseudonyms, and hide-device takes the one
 * the dataset published, so both test against these.
 */
const VECTORS = [
  {
    deviceKey: "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
    pseudonym: "ffe054fe7ae0cb6d",
  },
  {
    deviceKey: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", // gitleaks:allow (a test vector, not a secret)
    pseudonym: "a8ae6e6ee929abea",
  },
  {
    deviceKey: "f00dfacecafebeef00112233445566778899aabbccddeeff0011223344556677", // gitleaks:allow (a test vector, not a secret)
    pseudonym: "9c30d4e6ca9a674a",
  },
];

export const PSEUDONYM_VECTORS: readonly { deviceKey: DeviceKey; pseudonym: DevicePseudonym }[] =
  VECTORS.map((vector) => ({
    deviceKey: deviceKey.parse(vector.deviceKey),
    pseudonym: devicePseudonym.parse(vector.pseudonym),
  }));
