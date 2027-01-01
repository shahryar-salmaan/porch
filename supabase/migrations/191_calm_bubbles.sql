-- 191: chat bubbles without the line around them (the owner's wish, 1 Jan 2027): on every message it was louder than
-- the words. The dark ones are a little brighter instead, so they still stand out in a dark chat. Two keep their line,
-- because it is what they are: Neon and Gilt Edge. Only colours change; no new app is needed. Safe to run more than once.
update public.shop_items i set colors = n.colors::text[]
  from (values
    ('mishti', '{#FFC27A,#F7A145,#4A230A,none}'),
    ('bengaltiger', '{#FFA94A,#F07A18,#2B1005,none}'),
    ('panda', '{#F4F6FA,#DCE2EC,#17181C,none}'),
    ('lilacbunny', '{#E9DAFF,#CDB3F7,#3A1F48,none}'),
    ('crocodile', '{#278A4E,#1B6E3E,#FFFFFF,none}'),
    ('doelbird', '{#D9F2FF,#A9D9F5,#0D2A4A,none}'),
    ('rickshawbubble', '{#FFE36E,#FFB52E,#4A0A1E,none}'),
    ('chatime', '{#A8642F,#854519,#FFFFFF,none}'),
    ('shiulibloom', '{#15805C,#0D6048,#F2FFF8,none}'),
    ('reddragon', '{#C9222F,#96101F,#FFF3E0,none}'),
    ('voltage', '{#3D49B8,#2A338E,#FFFFFF,none}'),
    ('neonsign', '{#2A1052,#1A0A38,#F4EAFF,#FF3DCB}'),
    ('pixelgame', '{#4C55C8,#363D9C,#FFFFFF,none}'),
    ('outerspace', '{#5340BE,#35248A,#F4F0FF,none}'),
    ('goodnight', '{#5566C9,#3A4699,#FFFFFF,none}'),
    ('strawberrymilk', '{#FFC2D4,#FF9DBB,#6A0F30,none}'),
    ('snowday', '{#BFE3FF,#8CC4F5,#0C2E57,none}'),
    ('giltedge', '{#4B3A62,#33284E,#FFF0CF,#BC8B54}'),
    ('cutglass', '{#2A5FA3,#2F4490,#EFFCFF,none}'),
    ('camellia', '{#96315C,#6B1F48,#FFEFE6,none}'),
    ('waterlily', '{#1C7A6D,#145560,#EFFFF5,none}'),
    ('amethyst', '{#7048A8,#4C3284,#FFF3FF,none}'),
    ('switchboard', '{#3C6B5F,#294A52,#F0FFD8,none}')) n(id, colors)
 where i.id = n.id and i.kind = 'bubble';
