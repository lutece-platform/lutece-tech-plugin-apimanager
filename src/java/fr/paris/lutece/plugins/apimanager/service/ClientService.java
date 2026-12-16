/*
 * Copyright (c) 2002-2025, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.service;

import fr.paris.lutece.plugins.apimanager.business.api.ApiHome;
import fr.paris.lutece.plugins.apimanager.business.client.Client;
import fr.paris.lutece.plugins.apimanager.business.client.ClientHome;
import fr.paris.lutece.plugins.apimanager.business.client.ClientSecret;
import fr.paris.lutece.plugins.apimanager.business.client.ClientSecretHome;
import fr.paris.lutece.plugins.apimanager.business.client.ClientStatusEnum;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.history.HistoryTypeEnum;
import fr.paris.lutece.plugins.apimanager.business.instance.InstanceHome;
import fr.paris.lutece.plugins.apimanager.service.generator.IConfigGeneratorService;
import fr.paris.lutece.portal.service.util.AppException;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class ClientService extends AbstractService<Client>
{
    private static ClientService _instance;

    private ClientService( )
    {
    }

    public static ClientService getInstance( )
    {
        if ( _instance == null )
        {
            _instance = new ClientService( );
        }
        return _instance;
    }

    @Override
    public void create( final Client entity, final String user )
    {
        final Client client = ClientHome.create( entity );
        final String uuid = client.getUuid( );
        entity.getSecretList( ).forEach( clientSecret -> {
            clientSecret.setClient( client );
            ClientSecretHome.create( clientSecret );
        } );
        this.addNewHistory( uuid, HistoryTypeEnum.CREATE, user, "CLIENT "+entity.getName( ) );
    }

    @Override
    public void update( final Client entity, final String user )
    {
        ClientHome.update( entity );
        this.addNewHistory( entity.getUuid( ), HistoryTypeEnum.UPDATE, user, "CLIENT "+entity.getName( ) );
    }


    public void updateStatus( final String clientUuid, final String status, final String user )
    {
        ClientHome.updateStatus(clientUuid,status);
        Client client = ClientHome.findByPrimaryKey(clientUuid).orElse(null);
        this.addNewHistory( clientUuid, HistoryTypeEnum.UPDATE, user, "CLIENT "+(client != null ? client.getName():clientUuid) );
    }

    /**
     * The delete function is not available for client. This method performs the archive action. You shouldn't use this method.
     *
     * @param uuid
     *            the client uuid
     * @param user
     *            the user
     * @see ClientService#archive(String, String)
     */
    @Override
    @Deprecated
    public void delete( final String uuid, final String user )
    {
        this.archive( uuid, user );
    }

    @Override
    public List<String> getIdEntitiesList( final Map<String, String> mapFilterCriteria, final String columnToOrder, final String orderBy )
    {
        return ClientHome.getIdClientsList( mapFilterCriteria, columnToOrder, orderBy );
    }

    @Override
    public List<Client> getEntitiesListByIds( final List<String> listIds )
    {
        return ClientHome.getClientsListByIds( listIds );
    }

    public Optional<Client> getClientById( final String clientId, final Optional<String> secretEnvToLoad )
    {
        final Optional<Client> clientOpt = ClientHome.findByPrimaryKey( clientId );
        if ( secretEnvToLoad != null && secretEnvToLoad.isPresent( ) && clientOpt != null && clientOpt.isPresent( ) )
        {
            final ClientSecret clientSecret = ClientSecretHome.getByClientUuidAndEnv( clientId, secretEnvToLoad.get( ) );
            if ( clientSecret != null )
            {
                final Client client = clientOpt.get( );
                client.getSecretList( ).add( clientSecret );
                return Optional.of( client );
            }
        }
        return clientOpt;
    }

    /**
     * Statuses of a client whose OAuth2 client was never published, or was removed.
     */
    private static final Set<String> OAUTH2_NOT_PUBLISHED_STATUSES = Set.of( ClientStatusEnum.NEW.name( ), ClientStatusEnum.DRAFT.name( ),
            ClientStatusEnum.UNPUBLISHED.name( ) );

    /**
     * Tells whether the OAuth2 client may be published, completely or partly.
     *
     * @param client
     *            the client
     * @return true if the OAuth2 client must be removed to unpublish the client
     */
    public boolean isOauth2ClientPublished( final Client client )
    {
        return client.getStatus( ) != null && !OAUTH2_NOT_PUBLISHED_STATUSES.contains( client.getStatus( ) );
    }

    /**
     * Removes the published OAuth2 client of all the environments, then sets the client UNPUBLISHED.
     *
     * @param client
     *            the client
     * @param user
     *            the user
     * @param configGeneratorService
     *            the configuration generator
     * @throws AppException
     *             if the OAuth2 client cannot be removed from an environment
     */
    public void unpublishOauth2Client( final Client client, final String user, final IConfigGeneratorService configGeneratorService ) throws AppException
    {
        final List<Environement> environments = EnvironementService.getInstance( )
                .getEntitiesListByIds( EnvironementService.getInstance( ).getIdEntitiesList( ) );
        for ( final Environement environment : environments )
        {
            configGeneratorService.deleteOauth2Client( client, environment, user );
        }
        updateStatus( client.getUuid( ), ClientStatusEnum.UNPUBLISHED.name( ), user );
    }

    /**
     * Tells whether a client id is already used by another client. The client id is the clientId and the jwtKid of the OAuth2 client,
     * and the kid of the routes: the OAuth2 server refuses to start with two clients sharing it. Archived clients are included:
     * archiving is final, and a client archived before its OAuth2 client was removed may still have it published.
     *
     * @param clientId
     *            the client id
     * @param clientUuid
     *            the uuid of the client being modified, or null for a creation
     * @return true if another client already uses this client id
     */
    public boolean isClientIdUsed( final String clientId, final String clientUuid )
    {
        if ( clientId == null || clientId.trim( ).isEmpty( ) )
        {
            return false;
        }
        final String expected = clientId.trim( );
        return ClientHome.getClientsList( ).stream( )
                .filter( client -> clientUuid == null || !clientUuid.equals( client.getUuid( ) ) )
                .anyMatch( client -> client.getClientId( ) != null && expected.equals( client.getClientId( ).trim( ) ) );
    }

    public void archive( final String uuid, final String user )
    {
        ClientHome.findByPrimaryKey( uuid ).ifPresent( client -> {
            client.setArchived( true );
            ClientHome.update( client );
            this.addNewHistory( uuid, HistoryTypeEnum.ARCHIVE, user, "CLIENT "+client.getName( ) );
        } );
    }

    /**
     * returns the TAGS of all the entities.
     *
     * @return List of tags
     */
    public List<String> getAvailableTags(List<String> listIds )
    {
        return ClientHome.getAvailableTags( listIds );
    }


    /**
     * returns the TAGS of all the entities.
     *
     * @return List of tags
     */
    public List<String> getClientsByTags(List<String> tags )
    {
        return ClientHome.getuuidsByTags( tags );
    }
}
