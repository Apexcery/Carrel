// Writes the screenshot fixtures as JSON for the Android screenshot test: node screenshots/export-fixtures.ts <file>.
// (Node runs TypeScript as it is, so this needs no npm install.)

import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname } from 'node:path'
import { fixtures } from './fixtures.ts'

const file = process.argv[2]
if (!file) throw new Error('Usage: node screenshots/export-fixtures.ts <file>')
mkdirSync(dirname(file), { recursive: true })
writeFileSync(file, JSON.stringify(fixtures()))
