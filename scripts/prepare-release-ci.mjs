import { writeFile } from 'node:fs/promises';

// Synthetic Firebase configuration for unsigned CI builds only. Never use for distribution.
if (process.env.CI !== 'true') throw new Error('This fixture is restricted to CI');
const config = {
  project_info: { project_number: '123456789012', project_id: 'sevam-ci-fixture', storage_bucket: 'sevam-ci-fixture.appspot.com' },
  client: [{
    client_info: { mobilesdk_app_id: '1:123456789012:android:0123456789abcdef', android_client_info: { package_name: 'com.sevam.partner' } },
    api_key: [{ current_key: 'AIzaSyCIOnlyNotARealFirebaseKey00000000' }],
  }],
  configuration_version: '1',
};
await writeFile('app/google-services.json', JSON.stringify(config), { flag: 'wx' });
