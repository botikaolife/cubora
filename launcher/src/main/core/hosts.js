'use strict';

/**
 * Hosting providers where you can upload your own plugin, in alphabetical order within free and paid.
 * One entry each, so anyone can add one in a pull request. Only add a provider whose own pages say that
 * your own .jar files can be uploaded on that plan.
 */
module.exports = [
  { id: 'falixnodes', name: 'FalixNodes', free: true, url: 'https://guides.falixnodes.net/minecraft-plugins/getting-started-with-plugins', note: 'New free servers have 1 GB of memory and stop when nobody is on.' },
  { id: 'freemcserver', name: 'FreeMcServer', free: true, url: 'https://freemcserver.net', note: 'Up to 4 GB with adverts. The server has to be renewed every few hours.' },
  { id: 'kixa', name: 'Kixa', free: true, url: 'https://kixa.host', note: '2 GB of memory. The server sleeps when nobody is on.' },
  { id: 'apex', name: 'Apex Hosting', free: false, url: 'https://apexminecrafthosting.com/guides/minecraft/plugins/adding-a-plugin-to-your-server/', note: 'Upload over FTP into the plugins folder.' },
  { id: 'powerupstack', name: 'PowerUpStack', free: false, url: 'https://www.powerupstack.com', note: 'Own plugins need a paid plan; the free plan only has their list.' },
  { id: 'zap', name: 'ZAP-Hosting', free: false, url: 'https://zap-hosting.com/en/help/articles/minecraft-server-zap-hosting-plugin-uploader', note: 'Upload on the Files tab of the panel.' },
];
