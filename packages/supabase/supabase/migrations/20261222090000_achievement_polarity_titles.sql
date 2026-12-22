-- Achievement titles: polarity reads positive / negative (#1844).
--
-- The clients renamed a pebble's polarity from highlight / lowlight to
-- positive / negative (#1806, #1814). These two titles live only here, seeded
-- by 20261030090000. Slugs and stone_kind keep their names: clients match on
-- them. Each title changes only where it still holds its seeded words, so one
-- edited in the admin is kept. sync_achievement_catalog() never writes a title.

update public.achievements set title_en = 'First positive pebble'
 where slug = 'first-stone-highlight' and title_en = 'First highlight';
update public.achievements set title_fr = 'Premier galet positif'
 where slug = 'first-stone-highlight' and title_fr = 'Premier temps fort';

update public.achievements set title_en = 'First negative pebble'
 where slug = 'first-stone-lowlight' and title_en = 'First lowlight';
update public.achievements set title_fr = 'Premier galet négatif'
 where slug = 'first-stone-lowlight' and title_fr = 'Premier creux';
