# The backup format

A backup is one file. With its password, it can be opened by anyone and anything, now and in twenty years, whether or not
the app still exists. This page has all there is to know for that. [`tools/open_backup.py`](../tools/open_backup.py) does
it in about a hundred lines.

This is version 1. Numbers have four bytes, the most significant one first.

## From the outside

| Bytes | What |
|---|---|
| 0 to 7 | `VAULTBAK`, in ASCII |
| 8 to 11 | Version of the format: 1 |
| 12 to 15 | Argon2id: memory in KiB |
| 16 to 19 | Argon2id: passes (iterations) |
| 20 to 23 | Argon2id: lanes (parallelism) |
| 24 to 39 | Salt |
| 40 to the end | The encrypted stream |

## From the password to the key

1. Take the password in Unicode normalisation form C, as UTF-8.
2. Run Argon2id, version 1.3 (0x13), over it with the salt and the settings of the header, for 32 bytes. That is the key.

## The encrypted stream

It is Streaming AEAD as [Tink](https://developers.google.com/tink/streaming-aead) does it, with the parameters
`AES256_GCM_HKDF_1MB`. The associated data are the 40 bytes of the header, so a changed header is noticed as well.

With Tink, use the key above as the initial key material. Without it:

1. The stream starts with one byte, which is 40, then 32 bytes of salt and 7 bytes of nonce prefix.
2. Run HKDF with SHA-256 over the key, with that salt, and the 40 bytes of the header as info, for 32 bytes. This key
   encrypts the segments.
3. A segment ends at every full megabyte (1,048,576 bytes) of the stream, counted from its first byte, and at its end.
   The first segment starts behind the 40 bytes of step 1.
4. Each segment is AES-256-GCM, with a tag of 16 bytes at its end and no associated data. The nonce is the prefix, the
   number of the segment from 0 on in four bytes, and one byte that is 1 for the last segment and 0 for all others.

If a segment does not decrypt, the file was changed or cut short. If it is the first one, the password is most likely wrong.

## What is inside

Decrypted, it is an ordinary ZIP file:

- `items.json` comes first.
- `scans/` has the pictures and PDFs just as they were. The name of each one is its `id` in `items.json`.

```json
{
  "created": "2026-12-25T06:30:00Z",
  "masterPassword": true,
  "items": [
    {
      "id": "3f0c8f5e-6f0e-4b52-9d0b-0f1f6a3c9b11",
      "type": "identity",
      "title": "Passport",
      "person": "Asha",
      "tags": ["travel"],
      "favourite": true,
      "fields": [
        { "key": "number", "label": "Number", "value": "Z1234567", "secret": true },
        { "key": "expiry", "label": "Expiry date", "type": "date", "value": "2027-03-14", "due": true }
      ],
      "notes": "",
      "scans": [{ "id": "b7a1…", "name": "Front", "mime": "image/jpeg", "size": 482113 }],
      "remindDays": [30, 7, 1],
      "created": "2026-12-01T09:00:00Z",
      "updated": "2026-12-01T09:00:00Z"
    }
  ]
}
```

What has its usual value can be missing:

| Name | Meaning | When it is missing |
|---|---|---|
| `masterPassword` | Whether the password of the file was the master password of the vault | Never |
| `type` of an item | `identity`, `card`, `bank`, `insurance`, `vehicle`, `warranty`, `note` or `custom` | Never |
| `person`, `notes` | Text | Empty |
| `tags`, `fields`, `scans` | Lists | Empty |
| `favourite` | Whether it is pinned to the home screen | `false` |
| `remindDays` | How many days before a date there is a reminder. An empty list means none | 30, 7 and 1 |
| `key` of a field | Which field of the app's template it is | One of the owner's own |
| `type` of a field | How `value` is written, see below | `text` |
| `value` | The value | Empty |
| `secret` | Whether the app hides it until it is tapped | `false` |
| `due` | Whether something ends on this date | `false` |

| `type` of a field | `value` |
|---|---|
| `text`, `number`, `phone` | As it was typed. Card numbers have no gaps |
| `date` | `2027-03-14` |
| `month` | `2027-03` |
| `period` | An ISO 8601 period, such as `P2Y` or `P18M`. A warranty runs from the field `bought` |

## New versions

A new field that older apps can do without does not change the version, and readers skip names that they do not know. Anything
that an older app would misread, or lose, does. The app keeps opening every version there ever was.
[A file from the first one](../core/src/test/resources/backup-v1.vault), with the password `correct horse`, is part of
the tests.
