# Operations

Running the live site: how library imports are queued, how the auth emails are set up, and how to handle copyright takedowns.

## Library imports

Goodreads, StoryGraph, and Carrel imports run in batches of about a minute, each queuing the next. Cloud Run only gives the API CPU while it handles a request, so in production each batch arrives from the Cloud Tasks queue `carrel-imports` (europe-west1) as a request to `/internal/imports/{id}/process`, signed as the `carrel-api` service account (settings under `Imports:Queue` in `appsettings.json`). Locally there's no queue, and batches run in the API process.

Imports only use Hardcover capacity readers aren't using, and pause for the day once fewer than 1,000 of Hardcover's daily requests are left. Progress is saved per row, so an import carries on after a restart; one that stalls is queued again when the reader opens the import page.

## Auth emails

Supabase sends sign-up, invitation, password reset, and email change emails through Resend (SMTP, from `no-reply@carrel.zenithal.co.uk`). Their templates are customised in Supabase (Authentication → Emails → Templates). Each template's link must point at the site, not Supabase's own address:

```
{{ .SiteURL }}/auth/confirm?token_hash={{ .TokenHash }}&type=<type>
```

with `type` `email` (confirm sign-up), `invite`, `recovery` (reset password), or `email_change`. That page confirms the link and signs the reader in; with the app installed, the link opens the app, which does the same. Links last an hour (Email OTP expiration 3600).

## Copyright takedowns

When a valid notice arrives (see `/copyright`), hide the material by setting a flag on the book in the Supabase SQL Editor. Book refreshes don't clear these flags.

```sql
-- Hide the cover (the book's and its editions') everywhere Carrel shows the book, including search and series pages.
update books set cover_suppressed = true where id = <book id>;

-- Hide the description.
update books set description_suppressed = true where id = <book id>;
```

The book id is the number in the page address, e.g. `/books/20`. A book that only appears in search results has no row yet: open its page once to store it, then set the flag. Tell the source (Hardcover or Open Library, or Google Books for a description that links there) as well.

An author's photo or bio is hidden the same way, by the Hardcover id in the author page's address (`/authors/hardcover/<id>`). Author pages come live from Hardcover, so the author may not have a row yet; this adds one if needed:

```sql
-- Hide the photo, on the author's page and in search results.
insert into authors (name, hardcover_id, photo_suppressed) values ('<name>', <hardcover id>, true)
on conflict (hardcover_id) do update set photo_suppressed = true;

-- Hide the bio.
insert into authors (name, hardcover_id, bio_suppressed) values ('<name>', <hardcover id>, true)
on conflict (hardcover_id) do update set bio_suppressed = true;
```

Pages are cached for up to 12 hours, but the flags are checked on every request, so they take effect straight away. Hardcover sometimes merges duplicate authors; the flag belongs on the id the page's data gives as `hardcoverId` (from `/authors/hardcover/<id>` on the API), which is the merged record's.

Link previews follow the same flags, but Cloudflare keeps each one for up to 10 minutes. Chat apps also keep their own copies of previews they've already shown, which Carrel can't clear.

A profile picture is the reader's own upload, so it's removed outright. Find its file by the username in the profile's address (`/@username`):

```sql
select avatar_path from profiles where lower(username) = lower('<username>');
```

Delete that file in the Supabase dashboard (Storage, the `avatars` bucket; the path is a folder named after the reader's id, then the file), then clear it on the profile so the site shows the silhouette instead:

```sql
update profiles set avatar_path = null where lower(username) = lower('<username>');
```

The reader can upload another picture afterwards.

A review is hidden rather than deleted, so it can be put back if the report doesn't stand. Reviews are reported by email (the Report link on every review someone else wrote), which names the reader and the book page, `/books/<book id>`:

```sql
update library_entries set review_hidden = true
where book_id = <book id>
  and user_id = (select user_id from profiles where lower(username) = lower('<username>'));
```

The review disappears from the reader's profile and reviews page for everyone else straight away, and the API never sends it to anyone but the reader, who still sees it in their own library. Editing or deleting and rewriting it doesn't clear the flag, but removing the book from their library and adding it again starts a new entry without it, so check again if the same report comes back. To put it back, set `review_hidden = false` the same way.

Slurs and strong swearing are masked with asterisks in the reviews other readers see. The words are listed in `api/Carrel.Api/Library/WordFilter.cs`; the stored review isn't changed, so a change to the list applies to every review once it's deployed. Avoid words with an ordinary meaning, such as a book's subject or an author's name.
