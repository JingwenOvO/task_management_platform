import assert from 'node:assert/strict'
import test from 'node:test'
import {formatPackageProgress} from '../src/packageProgress.js'

test('formats submitted or completed package progress with a rounded percentage', () => {
  assert.equal(formatPackageProgress(9, 20), '9/20（45%）')
})

test('formats a package without frames as zero progress', () => {
  assert.equal(formatPackageProgress(0, 0), '0/0（0%）')
})
