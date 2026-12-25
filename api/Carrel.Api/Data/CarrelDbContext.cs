using Microsoft.EntityFrameworkCore;

namespace Carrel.Api.Data;

public class CarrelDbContext(DbContextOptions<CarrelDbContext> options) : DbContext(options)
{
    public DbSet<Book> Books => Set<Book>();
    public DbSet<Edition> Editions => Set<Edition>();
    public DbSet<Author> Authors => Set<Author>();
    public DbSet<BookAuthor> BookAuthors => Set<BookAuthor>();
    public DbSet<Series> Series => Set<Series>();
    public DbSet<BookSeries> BookSeries => Set<BookSeries>();
    public DbSet<Genre> Genres => Set<Genre>();
    public DbSet<BookGenre> BookGenres => Set<BookGenre>();
    public DbSet<LibraryEntry> LibraryEntries => Set<LibraryEntry>();
    public DbSet<Read> Reads => Set<Read>();
    public DbSet<Profile> Profiles => Set<Profile>();
    public DbSet<ReadingGoal> ReadingGoals => Set<ReadingGoal>();
    public DbSet<ReadingPosition> ReadingPositions => Set<ReadingPosition>();
    public DbSet<Bookmark> Bookmarks => Set<Bookmark>();
    public DbSet<ReadingSession> ReadingSessions => Set<ReadingSession>();
    public DbSet<LibraryImport> LibraryImports => Set<LibraryImport>();
    public DbSet<ImportItem> ImportItems => Set<ImportItem>();
    public DbSet<CustomShelf> CustomShelves => Set<CustomShelf>();
    public DbSet<CustomShelfEntry> CustomShelfEntries => Set<CustomShelfEntry>();
    public DbSet<Follow> Follows => Set<Follow>();
    public DbSet<Activity> Activities => Set<Activity>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.Entity<Book>(book =>
        {
            book.ToTable(t => t.HasCheckConstraint("ck_books_description_source",
                SnakeCaseEnumConverter<DescriptionSource>.CheckSql("description_source")));
            book.Property(b => b.DescriptionSource).HasConversion<SnakeCaseEnumConverter<DescriptionSource>>();
            book.Property(b => b.HardcoverRating).HasPrecision(3, 2);
            book.Property(b => b.FetchedAt).HasDefaultValueSql("now()");
            book.HasIndex(b => b.HardcoverId).IsUnique();
            book.HasIndex(b => b.OpenLibraryWorkKey).IsUnique();
        });

        modelBuilder.Entity<Edition>(edition =>
        {
            edition.ToTable(t =>
            {
                t.HasCheckConstraint("ck_editions_format", SnakeCaseEnumConverter<EditionFormat>.CheckSql("format"));
                t.HasCheckConstraint("ck_editions_page_count", "page_count > 0");
                t.HasCheckConstraint("ck_editions_audio_seconds", "audio_seconds > 0");
            });
            edition.Property(e => e.Format).HasConversion<SnakeCaseEnumConverter<EditionFormat>>();
            edition.HasIndex(e => e.BookId);
            edition.HasIndex(e => e.Isbn13).IsUnique();
            edition.HasIndex(e => e.Isbn10).IsUnique();
            edition.HasIndex(e => e.HardcoverEditionId).IsUnique();
            edition.HasIndex(e => e.OpenLibraryEditionKey).IsUnique();
        });

        modelBuilder.Entity<Author>(author =>
        {
            author.HasIndex(a => a.HardcoverId).IsUnique();
            author.HasIndex(a => a.OpenLibraryAuthorKey).IsUnique();
        });

        modelBuilder.Entity<BookAuthor>(bookAuthor =>
        {
            bookAuthor.HasKey(ba => new { ba.BookId, ba.AuthorId, ba.Role });
            bookAuthor.HasIndex(ba => ba.AuthorId);
        });

        modelBuilder.Entity<Series>(series => series.HasIndex(s => s.HardcoverId).IsUnique());

        modelBuilder.Entity<BookSeries>(bookSeries =>
        {
            bookSeries.HasKey(bs => new { bs.BookId, bs.SeriesId });
            bookSeries.HasIndex(bs => bs.SeriesId);
        });

        modelBuilder.Entity<Genre>(genre => genre.HasIndex(g => g.Name).IsUnique());

        modelBuilder.Entity<BookGenre>(bookGenre =>
        {
            bookGenre.HasKey(bg => new { bg.BookId, bg.GenreId });
            bookGenre.HasIndex(bg => bg.GenreId);
        });

        modelBuilder.Entity<LibraryEntry>(entry =>
        {
            entry.ToTable(t =>
            {
                t.HasCheckConstraint("ck_library_entries_status", SnakeCaseEnumConverter<ReadingStatus>.CheckSql("status"));
                t.HasCheckConstraint("ck_library_entries_progress_unit", SnakeCaseEnumConverter<ProgressUnit>.CheckSql("progress_unit"));
                t.HasCheckConstraint("ck_library_entries_progress_pair", "(progress_unit is null) = (progress_value is null)");
                t.HasCheckConstraint("ck_library_entries_progress_value", "progress_value >= 0");
                t.HasCheckConstraint("ck_library_entries_progress_percent", "progress_percent between 0 and 100");
                t.HasCheckConstraint("ck_library_entries_rating", "rating between 0.5 and 5 and mod(rating * 2, 1) = 0");
                t.HasCheckConstraint("ck_library_entries_review", "(review is null) = (reviewed_at is null)");
            });
            entry.Property(e => e.Status).HasConversion<SnakeCaseEnumConverter<ReadingStatus>>();
            entry.Property(e => e.ProgressUnit).HasConversion<SnakeCaseEnumConverter<ProgressUnit>>();
            entry.Property(e => e.Rating).HasPrecision(2, 1);
            entry.Property(e => e.ProgressPercent).HasPrecision(5, 2);
            entry.Property(e => e.AddedAt).HasDefaultValueSql("now()");
            entry.Property(e => e.UpdatedAt).HasDefaultValueSql("now()");

            // user_id references auth.users, which EF Core doesn't model; that foreign key is added in the migration.
            entry.HasIndex(e => new { e.UserId, e.BookId }).IsUnique();
            entry.HasIndex(e => new { e.UserId, e.Status });
            entry.HasIndex(e => e.BookId);
            entry.HasIndex(e => e.EditionId);
            // A reader's reviews, newest first, for profiles and activity.
            entry.HasIndex(e => new { e.UserId, e.ReviewedAt }).HasFilter("reviewed_at is not null");

            entry.HasOne(e => e.Book).WithMany().OnDelete(DeleteBehavior.Restrict);
            entry.HasOne(e => e.Edition).WithMany().OnDelete(DeleteBehavior.SetNull);
        });

        modelBuilder.Entity<Profile>(profile =>
        {
            // user_id references auth.users and usernames are unique ignoring case; both are added in the migration.
            profile.HasKey(p => p.UserId);
            profile.ToTable(t => t.HasCheckConstraint("ck_profiles_username", "username ~ '^[A-Za-z0-9_-]{3,20}$'"));
            profile.Property(p => p.CreatedAt).HasDefaultValueSql("now()");
            profile.Property(p => p.UpdatedAt).HasDefaultValueSql("now()");
            // The default makes profiles from before the column public. EF always sends the value, since it would
            // otherwise leave out false (the CLR default) and the database would fill in true.
            profile.Property(p => p.IsPublic).HasDefaultValue(true).ValueGeneratedNever();
            profile.Property(p => p.RecordsSessions).HasDefaultValue(true).ValueGeneratedNever();
        });

        modelBuilder.Entity<ReadingGoal>(goal =>
        {
            // user_id references auth.users; added in the migration.
            goal.HasKey(g => new { g.UserId, g.Year });
            goal.ToTable(t => t.HasCheckConstraint("ck_reading_goals_books", $"books between 1 and {ReadingGoal.MaxBooks}"));
            goal.Property(g => g.CreatedAt).HasDefaultValueSql("now()");
            goal.Property(g => g.UpdatedAt).HasDefaultValueSql("now()");
        });

        modelBuilder.Entity<CustomShelf>(shelf =>
        {
            // user_id references auth.users, and names are unique per reader ignoring case (an index on user_id and
            // lower(name), which also finds a reader's shelves); both are added in the migration.
            shelf.ToTable(t => t.HasCheckConstraint("ck_custom_shelves_name", $"char_length(name) between 1 and {CustomShelf.MaxNameLength}"));
            shelf.Property(s => s.CreatedAt).HasDefaultValueSql("now()");
            shelf.Property(s => s.UpdatedAt).HasDefaultValueSql("now()");
        });

        modelBuilder.Entity<CustomShelfEntry>(entry =>
        {
            entry.HasKey(e => new { e.ShelfId, e.BookId });
            entry.HasIndex(e => e.BookId);
            entry.Property(e => e.AddedAt).HasDefaultValueSql("now()");
            entry.HasOne(e => e.Shelf).WithMany(s => s.Entries).OnDelete(DeleteBehavior.Cascade);
            // A book can't be deleted while it's on a shelf, like library entries.
            entry.HasOne(e => e.Book).WithMany().OnDelete(DeleteBehavior.Restrict);
        });

        modelBuilder.Entity<ReadingPosition>(position =>
        {
            position.HasKey(p => p.LibraryEntryId);
            position.ToTable(t =>
            {
                t.HasCheckConstraint("ck_reading_positions_progression", "progression between 0 and 1");
                t.HasCheckConstraint("ck_reading_positions_locator", $"char_length(locator) <= {ReadingPosition.MaxLocatorLength}");
            });
            position.Property(p => p.Progression).HasPrecision(7, 6);
            position.HasOne(p => p.LibraryEntry).WithOne().HasForeignKey<ReadingPosition>(p => p.LibraryEntryId).OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<Bookmark>(bookmark =>
        {
            bookmark.HasKey(b => new { b.LibraryEntryId, b.Id });
            bookmark.ToTable(t =>
            {
                t.HasCheckConstraint("ck_bookmarks_progression", "progression between 0 and 1");
                t.HasCheckConstraint("ck_bookmarks_locator", $"char_length(locator) <= {ReadingPosition.MaxLocatorLength}");
            });
            bookmark.Property(b => b.Id).ValueGeneratedNever();
            bookmark.Property(b => b.Progression).HasPrecision(7, 6);
            bookmark.HasOne(b => b.LibraryEntry).WithMany().HasForeignKey(b => b.LibraryEntryId).OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<ReadingSession>(session =>
        {
            // The id comes from the device, so it's only trusted within the reader's own entry.
            session.HasKey(s => new { s.LibraryEntryId, s.Id });
            session.Property(s => s.Id).ValueGeneratedNever();
            session.ToTable(t =>
            {
                t.HasCheckConstraint("ck_reading_sessions_seconds", $"seconds between {ReadingSession.MinSeconds} and {ReadingSession.MaxSeconds}");
                t.HasCheckConstraint("ck_reading_sessions_progression", "start_progression between 0 and 1 and end_progression between 0 and 1");
                t.HasCheckConstraint("ck_reading_sessions_times", "last_read_at >= started_at");
            });
            session.Property(s => s.StartProgression).HasPrecision(7, 6);
            session.Property(s => s.EndProgression).HasPrecision(7, 6);
            session.HasOne(s => s.LibraryEntry).WithMany().OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<Read>(read =>
        {
            read.ToTable(t =>
            {
                t.HasCheckConstraint("ck_reads_dates", "finished_on >= started_on");
                t.HasCheckConstraint("ck_reads_finished_date_unknown", "not (finished_date_unknown and finished_on is not null)");
            });
            read.Ignore(r => r.IsOpen);
            read.HasIndex(r => r.LibraryEntryId);
        });

        modelBuilder.Entity<LibraryImport>(import =>
        {
            import.ToTable("library_imports", t =>
            {
                t.HasCheckConstraint("ck_library_imports_source", SnakeCaseEnumConverter<ImportSource>.CheckSql("source"));
                t.HasCheckConstraint("ck_library_imports_state", SnakeCaseEnumConverter<ImportState>.CheckSql("state"));
            });
            import.Property(i => i.Source).HasConversion<SnakeCaseEnumConverter<ImportSource>>();
            import.Property(i => i.State).HasConversion<SnakeCaseEnumConverter<ImportState>>();
            import.Property(i => i.CreatedAt).HasDefaultValueSql("now()");
            import.Property(i => i.UpdatedAt).HasDefaultValueSql("now()");
            // user_id references auth.users, which EF Core doesn't model; that foreign key is added in the migration.
            import.HasIndex(i => new { i.UserId, i.CreatedAt });
        });

        modelBuilder.Entity<ImportItem>(item =>
        {
            item.ToTable("import_items", t =>
            {
                t.HasCheckConstraint("ck_import_items_status", SnakeCaseEnumConverter<ReadingStatus>.CheckSql("status"));
                t.HasCheckConstraint("ck_import_items_match", SnakeCaseEnumConverter<ImportMatch>.CheckSql("match"));
                t.HasCheckConstraint("ck_import_items_rating", "rating between 0.5 and 5 and mod(rating * 2, 1) = 0");
                t.HasCheckConstraint("ck_import_items_progress_unit", SnakeCaseEnumConverter<ProgressUnit>.CheckSql("progress_unit"));
            });
            item.Property(i => i.Status).HasConversion<SnakeCaseEnumConverter<ReadingStatus>>();
            item.Property(i => i.Match).HasConversion<SnakeCaseEnumConverter<ImportMatch>>();
            item.Property(i => i.Rating).HasPrecision(2, 1);
            item.Property(i => i.ProgressUnit).HasConversion<SnakeCaseEnumConverter<ProgressUnit>>();
            item.Property(i => i.ProgressPercent).HasPrecision(5, 2);
            item.OwnsMany(i => i.Reads, reads => reads.ToJson());
            // Rows from before the columns have no shelves, and are library rows.
            item.Property(i => i.Shelves).HasDefaultValueSql("'{}'");
            item.Property(i => i.ShelveOnly).HasDefaultValue(false);
            item.HasIndex(i => new { i.ImportId, i.Row }).IsUnique();
            item.HasIndex(i => i.BookId);
            item.HasOne(i => i.Import).WithMany(i => i.Items).OnDelete(DeleteBehavior.Cascade);
            // A book can't be deleted while an import points at it, like library entries.
            item.HasOne(i => i.Book).WithMany().OnDelete(DeleteBehavior.Restrict);
        });

        modelBuilder.Entity<Follow>(follow =>
        {
            follow.HasKey(f => new { f.FollowerId, f.FolloweeId });
            follow.ToTable(t => t.HasCheckConstraint("ck_follows_not_self", "follower_id <> followee_id"));
            follow.Property(f => f.CreatedAt).HasDefaultValueSql("now()");
            // Finds a reader's followers and requests; the key finds who they follow.
            follow.HasIndex(f => new { f.FolloweeId, f.Approved });
            // Following needs a profile on both sides, and goes with either (account deletion deletes the profile).
            follow.HasOne<Profile>().WithMany().HasForeignKey(f => f.FollowerId).OnDelete(DeleteBehavior.Cascade);
            follow.HasOne<Profile>().WithMany().HasForeignKey(f => f.FolloweeId).OnDelete(DeleteBehavior.Cascade);
        });

        modelBuilder.Entity<Activity>(activity =>
        {
            activity.ToTable("activities", t => t.HasCheckConstraint("ck_activities_kind", SnakeCaseEnumConverter<ActivityKind>.CheckSql("kind")));
            activity.Property(a => a.Kind).HasConversion<SnakeCaseEnumConverter<ActivityKind>>();
            activity.HasIndex(a => new { a.LibraryEntryId, a.Kind }).IsUnique();
            activity.HasIndex(a => new { a.UserId, a.OccurredAt });
            // The database deletes it with its library entry, so removing a book and "Delete book data" (bulk deletes
            // that skip EF) take its activity with them.
            activity.HasOne(a => a.LibraryEntry).WithMany().OnDelete(DeleteBehavior.Cascade);
        });
    }
}
