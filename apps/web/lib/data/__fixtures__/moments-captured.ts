// Response bodies the other surfaces captured from the linked project on
// 2026-10-13, copied BYTE FOR BYTE (#1050). They carry what the server really
// emits: jsonb `"key": value` spacing and key order, `+00:00` offsets,
// microsecond timestamps, explicit nulls, reference-data UUIDs that are not
// RFC 4122 v4, and long float strings. Never reformat them: a same-surface
// round-trip cannot catch a decoder bug these would (root CLAUDE.md).
// String.raw keeps every byte; the tests assert the lengths the sources assert.

// ---------------------------------------------------------------------------
// iOS — apps/ios/PebblesTests/Moments/MomentFixtures+Captured.swift
// ---------------------------------------------------------------------------

/** `Captured.detailCompleted`: GET v_moments_full, "Coffee", collection-sourced glyph, collections Autumn / Wins. */
export const IOS_DETAIL_COMPLETED = String.raw`{"id":"daa2a992-16d1-459a-90d0-e3d42fb863a9","user_id":"907e7d76-00d3-4e53-82a3-4849bf0a9614","name":"Coffee","description":null,"happened_at":"2026-10-12T08:30:00+00:00","hidden_at":null,"created_at":"2026-10-13T00:12:41.376669+00:00","updated_at":"2026-10-13T00:12:41.376669+00:00","snaps":[],"pebble":{"id": "bdbc0b70-f8db-46ef-873f-f93a1ccd72dc", "cards": [], "glyph": {"id": "f738661b-6f49-448e-916c-443fed751475", "name": "domain:hobbies", "source": "collection", "strokes": [{"d": "M80.3,79.73 Q72.23,80.22 70.03,84.00999999999999 Q67.83,87.8 67.955,90.36500000000001 Q68.08,92.93 71.99000000000001,92.93 Q75.9,92.93 78.95500000000001,91.1 Q82.01,89.27 83.355,86.82499999999999 Q84.7,84.38 84.21000000000001,79.125 Q83.72,73.87 78.1,61.400000000000006 Q72.48,48.93 72.48,44.775 Q72.48,40.62 75.045,38.91 Q77.61,37.2 84.33500000000001,36.71 Q91.06,36.22 95.33500000000001,40.620000000000005 Q99.61,45.02 100.345,51.255 Q101.08,57.49 94.47999999999999,57.245000000000005 Q87.88,57 87.755,54.435 Q87.63,51.87 90.445,50.644999999999996 L93.26,49.42", "width": 6}, {"d": "M168.3,122.76 Q158.77,120.8 157.18,126.78999999999999 Q155.59,132.78 160.965,133.025 Q166.34,133.27 169.4,130.58 Q172.46,127.89 172.46,123.97999999999999 Q172.46,120.07 166.47,106.99 Q160.48,93.91 165.61,93.545 Q170.74,93.18 181.255,86.45500000000001 Q191.77,79.73 195.315,88.53 Q198.86,97.33 198.98000000000002,103.685 Q199.1,110.04 197.265,111.875 Q195.43,113.71 191.275,114.32 Q187.12,114.93 186.755,111.265 Q186.39,107.6 189.935,105.4 L193.48,103.2", "width": 6}, {"d": "M130.17,82.18 Q123.32,81.44 122.22,86.82 Q121.12,92.2 126.86500000000001,92.69 Q132.61,93.18 137.745,76.555 Q142.88,59.93 147.155,57.730000000000004 Q151.43,55.53 151.8,63.355000000000004 L152.17,71.18", "width": 6}, {"d": "M104.74,130.09 Q97.66,131.56 97.9,138.525 Q98.14,145.49 102.53999999999999,145.49 Q106.94,145.49 109.50999999999999,139.5 Q112.08,133.51 111.83500000000001,127.155 Q111.59,120.8 107.92500000000001,110.78 Q104.26,100.76 108.045,101.49000000000001 Q111.83,102.22 115.375,108.945 L118.92,115.67", "width": 6}, {"d": "M64.66,130.09 Q56.1,131.31 55,134 Q53.9,136.69 57.32,136.69 Q60.74,136.69 61.11,132.78 Q61.48,128.87 52.31,113.1 Q43.14,97.33 47.42,97.33 Q51.7,97.33 55.735,101.245 L59.77,105.16", "width": 6}], "view_box": "0 0 200 200"}, "souls": [{"id": "91034f33-4240-4842-8236-4d797c46ac30", "name": "Ana"}], "domains": [{"id": "574216e8-8a96-9059-b3de-cfa568b76016", "name": "Passions", "slug": "hobbies", "label": "Self-actualization"}], "emotion": {"id": "332cabe9-c76d-d737-bba6-f2d7024de808", "name": "Disgust", "slug": "disgusted", "color": "#8E4242"}, "intensity": 2, "created_at": "2026-10-13T00:12:41.550659+00:00", "emotion_id": "332cabe9-c76d-d737-bba6-f2d7024de808", "updated_at": "2026-10-13T00:12:41.550659+00:00", "visibility": "private", "collections": [{"id": "0da36370-3a59-44c4-94e6-a49830a73339", "name": "Autumn", "glyph_id": "f738661b-6f49-448e-916c-443fed751475"}, {"id": "bcb62445-b353-4cc5-878e-e96431949cce", "name": "Wins", "glyph_id": null}], "positiveness": 1}}`

/** `Captured.detailPhoto`: GET v_moments_full, a photo-only moment (name null, one snap, pebble null). */
export const IOS_DETAIL_PHOTO = String.raw`{"id":"492238c2-e6c2-4cea-943b-26ea8e16b961","user_id":"907e7d76-00d3-4e53-82a3-4849bf0a9614","name":null,"description":null,"happened_at":"2026-10-11T19:04:51+00:00","hidden_at":null,"created_at":"2026-10-13T00:12:41.284597+00:00","updated_at":"2026-10-13T00:12:41.284597+00:00","snaps":[{"id": "d49168b5-b97a-4888-a787-43ec65bb416a", "sort_order": 0, "storage_path": "907e7d76-00d3-4e53-82a3-4849bf0a9614/d49168b5-b97a-4888-a787-43ec65bb416a"}],"pebble":null}`

/** `Captured.deleteMoment`: POST rpc/delete_moment. */
export const IOS_DELETE_MOMENT = String.raw`{"storage_paths": ["907e7d76-00d3-4e53-82a3-4849bf0a9614/d49168b5-b97a-4888-a787-43ec65bb416a"]}`

/** `Captured.saveMomentReturn`: POST rpc/save_moment, a JSON string. */
export const IOS_SAVE_MOMENT_RETURN = String.raw`"17873608-6d12-4f59-a2f2-5ebdc28a9be2"`

/** `Captured.errMomentEmpty`: the PostgREST error body of a refused save_moment. */
export const IOS_ERR_MOMENT_EMPTY = String.raw`{"code":"P0001","details":null,"hint":null,"message":"moment_empty"}`

/** `Captured.errNeedsDomain`: the PostgREST error body of a refused complete_pebble. */
export const IOS_ERR_NEEDS_DOMAIN = String.raw`{"code":"P0001","details":null,"hint":null,"message":"pebble_needs_domain"}`

// ---------------------------------------------------------------------------
// Android — apps/android/app/src/test/kotlin/app/pbbls/android/core/model/MomentProductionPayloadTest.kt
// select=id,name,description,happened_at,created_at,snaps,pebble: no
// user_id, no updated_at, so the decoder must not require them.
// ---------------------------------------------------------------------------

/** `V_MOMENTS_FULL_COMPLETED`: "Evening walk with Maya", domain-sourced glyph, a description. */
export const ANDROID_DETAIL_COMPLETED = String.raw`[{"id":"a951736e-9a07-4605-bf13-e779d6f0d43a","name":"Evening walk with Maya","description":"Long loop by the river.","happened_at":"2026-10-12T18:05:00+00:00","created_at":"2026-10-13T00:20:25.314887+00:00","snaps":[],"pebble":{"id": "e4ee586b-c229-4a7e-ab7d-bc820e51e1a5", "cards": [], "glyph": {"id": "fcdf4f49-f94b-49ca-aba6-e6c6f6837e81", "name": "domain:community", "source": "domain", "strokes": [{"d": "M54.53,138.07 Q52.4,133.27 52.935,124.73500000000001 Q53.47,116.2 56.67,107.66499999999999 Q59.87,99.13 61.47,98.72999999999999 Q63.07,98.33 66.535,104.6 Q70,110.87 74.66499999999999,127.135 Q79.33,143.4 79.72999999999999,125.135 Q80.13,106.87 82.66499999999999,100.2 Q85.2,93.53 87.33500000000001,91.93 Q89.47,90.33 90.8,90.33 Q92.13,90.33 95.865,98.19999999999999 Q99.6,106.07 101.865,121.39999999999999 Q104.13,136.73 106.265,123.13 Q108.4,109.53 115.065,100.6 Q121.73,91.67 123.6,92.2 Q125.47,92.73 127.735,98.86500000000001 Q130,105 134.265,123.535 Q138.53,142.07 139.865,129.935 Q141.2,117.8 143.46499999999997,113.265 Q145.73,108.73 149.065,105.80000000000001 Q152.4,102.87 155.60000000000002,103.135 Q158.8,103.4 162,107.4 Q165.2,111.4 168,125.265 Q170.8,139.13 172.135,127.8 Q173.47,116.47 176.26999999999998,111.935 Q179.07,107.4 184,103 Q188.93,98.6 192.4,98.065 Q195.87,97.53 199.2,111.66499999999999 L202.53,125.8", "width": 6}, {"d": "M59.33,71.67 Q50,76.47 50,80.07 Q50,83.67 55.864999999999995,84.07 Q61.73,84.47 64.39999999999999,78.87 Q67.07,73.27 64,73.535 L60.93,73.8", "width": 6}, {"d": "M86,57.53 Q86.53,70.87 89.465,72.33500000000001 Q92.4,73.8 95.065,69.13499999999999 Q97.73,64.47 98,60.07 Q98.27,55.67 97.33500000000001,54.335 Q96.4,53 94.265,52.735 Q92.13,52.47 91.19999999999999,54.335 L90.27,56.2", "width": 6}, {"d": "M119.07,76.2 Q126.53,73.8 129.2,68.065 Q131.87,62.33 122.67,61.93 Q113.47,61.53 112.8,65.66499999999999 Q112.13,69.8 113.72999999999999,69.935 L115.33,70.07", "width": 6}, {"d": "M154.8,90.6 Q148.4,85.53 147.735,80.465 Q147.07,75.4 153.735,74.33500000000001 Q160.4,73.27 160.935,78.6 Q161.47,83.93 157.87,85.265 L154.27,86.6", "width": 6}, {"d": "M192.4,86.33 Q187.07,81.27 183.2,81 Q179.33,80.73 179.2,83.66499999999999 Q179.07,86.6 182.535,88.065 Q186,89.53 190.265,89.4 Q194.53,89.27 198.4,85.66999999999999 Q202.27,82.07 200.53500000000003,77.8 Q198.8,73.53 196.4,72.33 Q194,71.13 190.135,71.4 L186.27,71.67", "width": 6}, {"d": "M22.53,63.13 L33.2,65.53", "width": 6}, {"d": "M33.47,50.87 L38.8,60.47", "width": 6}, {"d": "M46.27,42.6 L45.47,54.07", "width": 6}, {"d": "M178,30.07 L179.07,40.47", "width": 6}, {"d": "M190.27,46.07 L192.93,30.87", "width": 6}, {"d": "M196.4,46.87 L211.07,38.6", "width": 6}], "view_box": "0 0 200 200"}, "souls": [{"id": "42fd1cba-e62c-480c-bda1-02697596d3b2", "name": "Maya"}], "domains": [{"id": "55a005c8-e2af-4f40-ad19-bd6914bee484", "name": "Community", "slug": "community", "label": "Those who share my culture or values"}], "emotion": {"id": "50a68890-f6bb-e67a-6655-e84ff0b71f49", "name": "Awe", "slug": "amazed", "color": "#A15C08"}, "intensity": 2, "created_at": "2026-10-13T00:20:25.347859+00:00", "emotion_id": "50a68890-f6bb-e67a-6655-e84ff0b71f49", "updated_at": "2026-10-13T00:20:25.347859+00:00", "visibility": "private", "collections": [{"id": "da4ecafe-8b23-4135-91ea-2d900883c8f8", "name": "Autumn walks", "glyph_id": null}], "positiveness": 0}}]`

/** `V_MOMENTS_FULL_NAMED`: a bare named moment. */
export const ANDROID_DETAIL_BARE_NAMED = String.raw`[{"id":"ffd58f73-0339-4590-ad0e-84b894a266d8","name":"Morning coffee on the balcony","description":"First cold morning of the season.","happened_at":"2026-10-12T06:40:00+00:00","created_at":"2026-10-13T00:20:24.890253+00:00","snaps":[],"pebble":null}]`

// ---------------------------------------------------------------------------
// HAND-MADE, not captured: IOS_DETAIL_PHOTO with the precision web wrote before
// the split (fractional happened_at and updated_at) and an empty description.
// ---------------------------------------------------------------------------

export const FRACTIONAL_WEB_ROW = String.raw`{"id":"492238c2-e6c2-4cea-943b-26ea8e16b961","user_id":"907e7d76-00d3-4e53-82a3-4849bf0a9614","name":null,"description":"","happened_at":"2026-10-06T17:42:09.123456+00:00","hidden_at":null,"created_at":"2026-10-13T00:12:41.284597+00:00","updated_at":"2026-10-06T17:42:10.654321+00:00","snaps":[{"id": "d49168b5-b97a-4888-a787-43ec65bb416a", "sort_order": 0, "storage_path": "907e7d76-00d3-4e53-82a3-4849bf0a9614/d49168b5-b97a-4888-a787-43ec65bb416a"}],"pebble":null}`

// ---------------------------------------------------------------------------
// Voice notes (#1727) — captured from the linked project on 2026-12-08, the
// owner's own rows, copied BYTE FOR BYTE. The web does not read them yet: these
// prove today's reader tolerates the trailing `voice` column and the
// `voice_storage_paths` key. select=id,user_id,name,description,happened_at,
// created_at,updated_at,snaps,pebble,voice (the web's list plus `voice`).
// The ids belong to a throwaway account deleted at the end of the capture.
// ---------------------------------------------------------------------------

/** GET v_moments_full, "Voice note on the train": `voice` is `{id, duration_ms, storage_path}`, in jsonb key order. */
export const WEB_DETAIL_VOICED = String.raw`[{"id":"da733068-331e-4152-b382-551fe60f1328","user_id":"6f7265ea-320e-4231-b94c-1f3f37bdf18c","name":"Voice note on the train","description":null,"happened_at":"2026-12-08T08:15:00+00:00","created_at":"2026-12-08T00:36:37.075622+00:00","updated_at":"2026-12-08T00:36:37.075622+00:00","snaps":[],"pebble":null,"voice":{"id": "02886352-41ed-44fd-85d9-4211eefaffa3", "duration_ms": 42000, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"}}]`

/** GET v_moments_full, "Quiet morning": an explicit `"voice":null`. */
export const WEB_DETAIL_VOICE_NULL = String.raw`[{"id":"1ef1025f-74da-4e82-939f-0edcbc94636b","user_id":"6f7265ea-320e-4231-b94c-1f3f37bdf18c","name":"Quiet morning","description":null,"happened_at":"2026-12-08T07:00:00+00:00","created_at":"2026-12-08T00:36:37.14683+00:00","updated_at":"2026-12-08T00:36:37.14683+00:00","snaps":[],"pebble":null,"voice":null}]`

/** POST rpc/delete_moment on the voiced moment: the snap paths stay empty, the file is under `voice_storage_paths`. */
export const WEB_DELETE_MOMENT_VOICE = String.raw`{"storage_paths": [], "voice_storage_paths": ["6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"]}`
