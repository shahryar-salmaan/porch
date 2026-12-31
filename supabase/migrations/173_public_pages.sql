begin;
-- 173: A public page for every profile: porch.bd/@name, open to people without an account.
-- It shows only what the person already shows to everyone. Nothing for private profiles, suspended accounts,
-- or people who turned it off (profiles.web_page); the answer is then the same as for a name nobody has.
-- Never in it: gender, birthday, relationship, friends, stories, comments, status, coins, or who shares an account.
-- The rule web.pages switches all pages on. It starts off: the privacy page promises to tell people in the app first.
-- Safe to run again.
set local lock_timeout = '2s';
alter table public.profiles add column if not exists web_page boolean not null default true;
grant update (web_page) on public.profiles to authenticated;

do $do$
declare d text := pg_get_functiondef('porch_private.rule_catalog()'::regprocedure);
begin
  if position('web.pages' in d) = 0 then
    if position('    ('||chr(39)||'bots.on'||chr(39) in d) = 0 then raise exception 'migration 173: rule_catalog looks different'; end if;
    execute replace(d, '    (''bots.on''', '    (''web.pages'',                 ''Profiles'',     ''Public pages'',                      ''porch.bd/@name opens without an account and shows what each person shows to everyone. 0 closes them all.'', 0, 0, 1),
    (''bots.on''');
  end if;
end $do$;
revoke all on function porch_private.rule_catalog() from public, anon, authenticated;

create or replace function public.public_page(p_username text)
returns jsonb language plpgsql stable security definer set search_path = public, pg_temp as $$
declare
  p public.profiles;
  d public.profile_details;
  worn jsonb;
begin
  if public.rule('web.pages') = 0 then return null; end if;
  select * into p from public.profiles where username = lower(left(trim(p_username), 30));
  if p.id is null or not p.web_page or p.is_private or public.owner_banned(p.id) then return null; end if;
  select * into d from public.profile_details where profile_id = p.id;
  select l.wears into worn from public.profile_looks l where l.profile_id = p.id;
  return jsonb_build_object(
    'profile', jsonb_build_object('look_id', p.id, 'username', p.username, 'display_name', p.display_name, 'bio', p.bio,
      'avatar_url', p.avatar_url, 'cover_url', p.cover_url, 'verified', p.verified, 'is_bot', p.is_bot, 'is_page', p.is_page,
      'page_category', p.page_category),
    'followers', (select count(*) from public.follows f where f.followee = p.id and f.status = 'accepted'),
    -- only what is set to Everyone
    'about', (select coalesce(jsonb_object_agg(x.col, x.val), '{}'::jsonb)
      from (values ('places', 'current_city', to_jsonb(d.current_city)), ('places', 'hometown', to_jsonb(d.hometown)),
                   ('work', 'work', to_jsonb(d.work)), ('education', 'education', to_jsonb(d.education)),
                   ('hobbies', 'hobbies', to_jsonb(d.hobbies)), ('languages', 'languages', to_jsonb(d.languages)),
                   ('pronouns', 'pronouns', to_jsonb(d.pronouns)), ('website', 'website', to_jsonb(d.website)),
                   ('links', 'links', to_jsonb(d.links))) x(part, col, val)
      where d.profile_id is not null and x.val not in ('""'::jsonb, '[]'::jsonb)
        and public.about_allows(coalesce(d.field_visibility->>x.part, d.visibility), false)),
    'wears', coalesce(worn, '{}'::jsonb) - 'bubble',
    'items', (select coalesce(jsonb_agg(to_jsonb(i)), '[]'::jsonb) from public.shop_items i
      where i.kind <> 'bubble' and i.id in (select e.value from jsonb_each_text(coalesce(worn, '{}'::jsonb)) e)),
    -- their own posts for everyone; a quote stays out, because the post inside may belong to somebody private
    'posts', (select coalesce(jsonb_agg(jsonb_build_object('id', q.id, 'body', left(q.body, 300), 'image_url', q.image_url,
                'photos', cardinality(q.additional_image_urls), 'video', q.video is not null, 'created_at', q.created_at)
                order by q.created_at desc, q.id desc), '[]'::jsonb)
      from (select po.* from public.posts po
             where po.author_id = p.id and po.audience = 'public' and po.community_id is null
               and not po.hidden_from_profile and po.quote_of is null and (po.body <> '' or po.image_url is not null)
             order by po.created_at desc, po.id desc limit 6) q));
end;
$$;
revoke all on function public.public_page(text) from public;
grant execute on function public.public_page(text) to anon, authenticated;
commit;
