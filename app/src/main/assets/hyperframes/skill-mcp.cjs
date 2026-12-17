// Hyperframes MCP server: lets a coding agent list the bundled motion blocks and
// render one into the project, where the workspace Preview tab picks it up.
// Runs inside the sandbox with node; stdio JSON-RPC only, no network access.
const { cpSync, existsSync, mkdirSync, readFileSync, writeFileSync } = require('node:fs');
const { join, resolve } = require('node:path');
const readline = require('node:readline');

const [workspace, blocksDir] = process.argv.slice(2);
if (!workspace || !blocksDir) {
  process.stderr.write('hyperframes MCP: workspace and blocks directory are required.\n');
  process.exit(2);
}

const root = resolve(workspace);
const blocksRoot = resolve(blocksDir);
// Kept next to the project sources (not a dot-directory) so the file tree shows the
// render and the Preview tab can open `hyperframes/index.html` from disk.
const OUTPUT_DIR = 'hyperframes';
const MAX_SOURCE_BYTES = 200 * 1024;
const PROTOCOL_VERSION = '2025-06-18';

let blocks = [];
try {
  blocks = JSON.parse(readFileSync(join(blocksRoot, 'blocks.json'), 'utf8'));
} catch {
  blocks = [];
}

const TOOLS = [
  {
    name: 'hyperframes_list',
    description: 'List the bundled Hyperframes HTML motion blocks (id, title, description).',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
  },
  {
    name: 'hyperframes_render',
    description:
      'Render one Hyperframes block into the project as hyperframes/index.html so it can be seen in the Preview tab. ' +
      'Use hyperframes_list first to pick a block id.',
    inputSchema: {
      type: 'object',
      properties: { block: { type: 'string', description: 'Block id from hyperframes_list.' } },
      required: ['block'],
      additionalProperties: false,
    },
  },
  {
    name: 'hyperframes_source',
    description: 'Return the HTML source of one Hyperframes block so it can be copied or edited.',
    inputSchema: {
      type: 'object',
      properties: { block: { type: 'string', description: 'Block id from hyperframes_list.' } },
      required: ['block'],
      additionalProperties: false,
    },
  },
];

function reply(value) {
  process.stdout.write(JSON.stringify(value) + '\n');
}

function fail(id, message) {
  reply({ jsonrpc: '2.0', id, error: { code: -32602, message } });
}

function blockById(id) {
  if (typeof id !== 'string' || !id.trim()) {
    throw new Error('Choose a block id from hyperframes_list.');
  }
  const block = blocks.find(entry => entry.id === id.trim());
  if (!block) {
    throw new Error(`Unknown Hyperframes block "${id}". Call hyperframes_list to see the bundled blocks.`);
  }
  return block;
}

function blockHtmlPath(block) {
  const path = join(blocksRoot, block.html);
  if (!existsSync(path)) throw new Error(`The bundled HTML for "${block.id}" is missing.`);
  return path;
}

function render(block) {
  const target = join(root, OUTPUT_DIR);
  mkdirSync(target, { recursive: true });
  writeFileSync(join(target, 'index.html'), readFileSync(blockHtmlPath(block)));
  const lib = join(blocksRoot, 'lib');
  if (existsSync(lib)) cpSync(lib, join(target, 'lib'), { recursive: true });
  writeFileSync(
    join(target, 'block.json'),
    JSON.stringify({ id: block.id, title: block.title, description: block.description }, null, 2) + '\n',
  );
  return `${OUTPUT_DIR}/index.html`;
}

function callTool(name, args) {
  if (name === 'hyperframes_list') {
    if (blocks.length === 0) return 'No Hyperframes blocks are bundled with this build.';
    return JSON.stringify(blocks.map(({ id, title, description }) => ({ id, title, description })), null, 2);
  }
  if (name === 'hyperframes_render') {
    const block = blockById(args?.block);
    const output = render(block);
    return `Rendered "${block.title}" to ${output}. Open the Preview tab to see it.`;
  }
  if (name === 'hyperframes_source') {
    const block = blockById(args?.block);
    const source = readFileSync(blockHtmlPath(block), 'utf8');
    if (source.length > MAX_SOURCE_BYTES) {
      throw new Error(`"${block.id}" is larger than ${MAX_SOURCE_BYTES} bytes; open ${block.html} from Files instead.`);
    }
    return source;
  }
  throw new Error(`Unknown tool "${name}".`);
}

readline
  .createInterface({ input: process.stdin })
  .on('line', line => {
    let message;
    try {
      message = JSON.parse(line);
    } catch {
      reply({ jsonrpc: '2.0', id: null, error: { code: -32700, message: 'Invalid JSON.' } });
      return;
    }
    const { id, method, params } = message;
    if (id === undefined || id === null) return;
    if (method === 'initialize') {
      reply({
        jsonrpc: '2.0',
        id,
        result: {
          protocolVersion: PROTOCOL_VERSION,
          capabilities: { tools: {} },
          serverInfo: { name: 'hyperframes', version: '1' },
        },
      });
      return;
    }
    if (method === 'ping') {
      reply({ jsonrpc: '2.0', id, result: {} });
      return;
    }
    if (method === 'tools/list') {
      reply({ jsonrpc: '2.0', id, result: { tools: TOOLS } });
      return;
    }
    if (method === 'tools/call') {
      const name = params?.name;
      try {
        const text = callTool(name, params?.arguments ?? {});
        reply({ jsonrpc: '2.0', id, result: { content: [{ type: 'text', text }] } });
      } catch (error) {
        reply({ jsonrpc: '2.0', id, result: { isError: true, content: [{ type: 'text', text: error.message }] } });
      }
      return;
    }
    fail(id, 'This Hyperframes MCP operation is unavailable on the phone.');
  })
  .on('close', () => process.exit(0));
