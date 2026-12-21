using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Carrel.Api.Data.Migrations
{
    /// <inheritdoc />
    public partial class AddBookReviews : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.AddColumn<string>(
                name: "review",
                table: "library_entries",
                type: "text",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "review_contains_spoilers",
                table: "library_entries",
                type: "boolean",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "review_edited_at",
                table: "library_entries",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "review_hidden",
                table: "library_entries",
                type: "boolean",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<bool>(
                name: "review_is_private",
                table: "library_entries",
                type: "boolean",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "reviewed_at",
                table: "library_entries",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<string>(
                name: "review",
                table: "import_items",
                type: "text",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "review_contains_spoilers",
                table: "import_items",
                type: "boolean",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "review_edited_at",
                table: "import_items",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.AddColumn<bool>(
                name: "review_is_private",
                table: "import_items",
                type: "boolean",
                nullable: false,
                defaultValue: false);

            migrationBuilder.AddColumn<DateTimeOffset>(
                name: "reviewed_at",
                table: "import_items",
                type: "timestamp with time zone",
                nullable: true);

            migrationBuilder.CreateIndex(
                name: "ix_library_entries_user_id_reviewed_at",
                table: "library_entries",
                columns: new[] { "user_id", "reviewed_at" },
                filter: "reviewed_at is not null");

            migrationBuilder.AddCheckConstraint(
                name: "ck_library_entries_review",
                table: "library_entries",
                sql: "(review is null) = (reviewed_at is null)");
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropIndex(
                name: "ix_library_entries_user_id_reviewed_at",
                table: "library_entries");

            migrationBuilder.DropCheckConstraint(
                name: "ck_library_entries_review",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "review",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "review_contains_spoilers",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "review_edited_at",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "review_hidden",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "review_is_private",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "reviewed_at",
                table: "library_entries");

            migrationBuilder.DropColumn(
                name: "review",
                table: "import_items");

            migrationBuilder.DropColumn(
                name: "review_contains_spoilers",
                table: "import_items");

            migrationBuilder.DropColumn(
                name: "review_edited_at",
                table: "import_items");

            migrationBuilder.DropColumn(
                name: "review_is_private",
                table: "import_items");

            migrationBuilder.DropColumn(
                name: "reviewed_at",
                table: "import_items");
        }
    }
}
