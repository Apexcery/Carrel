using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Carrel.Api.Data.Migrations
{
    /// <inheritdoc />
    public partial class AddReadingSessions : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<bool>(
                name: "records_sessions",
                table: "profiles",
                type: "boolean",
                nullable: false,
                defaultValue: true);

            migrationBuilder.CreateTable(
                name: "reading_sessions",
                columns: table => new
                {
                    library_entry_id = table.Column<long>(type: "bigint", nullable: false),
                    id = table.Column<Guid>(type: "uuid", nullable: false),
                    started_at = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    started_on = table.Column<DateOnly>(type: "date", nullable: false),
                    last_read_at = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                    seconds = table.Column<int>(type: "integer", nullable: false),
                    start_progression = table.Column<decimal>(type: "numeric(7,6)", precision: 7, scale: 6, nullable: false),
                    end_progression = table.Column<decimal>(type: "numeric(7,6)", precision: 7, scale: 6, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("pk_reading_sessions", x => new { x.library_entry_id, x.id });
                    table.CheckConstraint("ck_reading_sessions_progression", "start_progression between 0 and 1 and end_progression between 0 and 1");
                    table.CheckConstraint("ck_reading_sessions_seconds", "seconds between 60 and 86400");
                    table.CheckConstraint("ck_reading_sessions_times", "last_read_at >= started_at");
                    table.ForeignKey(
                        name: "fk_reading_sessions_library_entries_library_entry_id",
                        column: x => x.library_entry_id,
                        principalTable: "library_entries",
                        principalColumn: "id",
                        onDelete: ReferentialAction.Cascade);
                });

            // RLS with no policies denies the Data API roles; the API connects as the table owner.
            migrationBuilder.Sql("alter table reading_sessions enable row level security;");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "reading_sessions");

            migrationBuilder.DropColumn(
                name: "records_sessions",
                table: "profiles");
        }
    }
}
