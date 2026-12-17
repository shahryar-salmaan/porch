# Staff roles

Porch has four staff roles. Roles belong to an **account** (so they cover all of that person's profiles).
Everything is checked by the database, not by the app, so hiding a button never gives or takes away power.

| What they can do | Owner | Admin | Moderator | Support |
| --- | :-: | :-: | :-: | :-: |
| See the overview numbers | ✓ | ✓ | ✓ | ✓ |
| Look people up | ✓ | ✓ | ✓ | ✓ |
| Read reports | ✓ | ✓ | ✓ | ✓ |
| Resolve reports, remove posts / comments / reported messages | ✓ | ✓ | ✓ | |
| Suspend someone for a while | ✓ | ✓ | ✓ | |
| Ban and unban | ✓ | ✓ | | |
| Approve or decline verification | ✓ | ✓ | | |
| Approve bots | ✓ | ✓ | | |
| Make moderators and support staff | ✓ | ✓ | | |
| Make or remove admins | ✓ | | | |
| Read the audit log | ✓ | ✓ | | |

Rules the database enforces:

- There is only **one owner**. Nobody can change their own role, and nobody can give a role higher than their own.
- **Nobody, not even the owner, can read private chats.** Staff only see a message when someone reports it.
- Staff can't approve their own verification request (except the owner, who has nobody above them).
- Every staff action (role changes, bans, removals, verification decisions) goes into the **audit log**.
- Group admins, group moderators and page admins are separate. Being a group admin gives no staff power.

## Making yourself the owner

When you run `003_public_launch.sql` on your existing database, the account that owns the Founder profile
becomes the owner automatically, and other old admins become admins.

On a brand-new database, sign up in the app first, then run this once in Supabase **SQL Editor** (with your username):

```sql
insert into public.staff_roles (owner_id, role)
select po.owner_id, 'owner'
  from public.profile_owners po join public.profiles p on p.id = po.profile_id
 where p.username = 'yourusername'
on conflict (owner_id) do update set role = 'owner';
```

Refresh Porch: the **Admin** tab appears. Add other staff from **Admin → Staff**.
